// Package server assembles the HTTP handler: it wires each feature's routes
// and wraps them in the shared middleware. A new feature gets one line here.
package server

import (
	"context"
	"database/sql"
	"io/fs"
	"log/slog"
	"mime"
	"net/http"
	"path"
	"strings"
	"time"

	"github.com/rudnam/wallet-app/internal/account"
	"github.com/rudnam/wallet-app/internal/config"
	"github.com/rudnam/wallet-app/internal/demo"
	"github.com/rudnam/wallet-app/internal/goals"
	"github.com/rudnam/wallet-app/internal/httpx"
	"github.com/rudnam/wallet-app/internal/mailer"
	"github.com/rudnam/wallet-app/internal/mcp"
	"github.com/rudnam/wallet-app/internal/moments"
	"github.com/rudnam/wallet-app/internal/notify"
	"github.com/rudnam/wallet-app/internal/prices"
	"github.com/rudnam/wallet-app/internal/recurring"
	"github.com/rudnam/wallet-app/internal/wallet"
	"github.com/rudnam/wallet-app/internal/widget"
)

func init() {
	// The runtime image has no /etc/mime.types, and Go doesn't know these.
	mime.AddExtensionType(".webmanifest", "application/manifest+json")
	mime.AddExtensionType(".ico", "image/x-icon")
}

// App is the app's complete HTTP handler.
type App struct {
	http.Handler
	accounts *account.Handler
	hourly   []func(context.Context) error
}

// RunHourly deletes what is only kept for a while (expired demos, the trash,
// the text of notifications that weren't payments), puts money aside for
// goals on its day and looks up fund prices, now and then every hour, until ctx ends: on time, whether or not anyone
// uses the app.
func (a *App) RunHourly(ctx context.Context) {
	hourly := time.NewTicker(time.Hour)
	defer hourly.Stop()
	for {
		for _, f := range a.hourly {
			if err := f(ctx); err != nil && ctx.Err() == nil {
				slog.Error("hourly work", "err", err)
			}
		}
		select {
		case <-hourly.C:
		case <-ctx.Done():
			return
		}
	}
}

// Wait blocks until the work requests left running in the background (such
// as sending an email) is done. Call it once the HTTP server has stopped
// taking requests, before closing the database.
func (a *App) Wait() { a.accounts.Wait() }

// New returns the app's complete HTTP handler. static is the built web app;
// version is reported by /healthz so you can tell which build is running.
func New(cfg config.Config, conn *sql.DB, static fs.FS, version string) *App {
	mux := http.NewServeMux()
	mux.Handle("GET /healthz", health(conn, version))
	if cfg.AndroidPackage != "" {
		mux.Handle("GET /.well-known/assetlinks.json", assetLinks(cfg.AndroidPackage, cfg.AndroidCertFingerprints))
	}
	mux.Handle("GET /api/downloads", downloads(cfg.AndroidAPK))
	mux.Handle("GET "+apkPath, apk(cfg.AndroidAPK))

	// Features
	var google *account.GoogleConfig
	if cfg.GoogleClientID != "" {
		google = &account.GoogleConfig{
			ClientID:     cfg.GoogleClientID,
			ClientSecret: cfg.GoogleClientSecret,
			RedirectURL:  cfg.PublicOrigin + "/api/auth/google/callback",
			AuthURL:      cfg.GoogleAuthURL,
			TokenURL:     cfg.GoogleTokenURL,
		}
	}
	sender := cfg.Mailer
	if sender == nil && cfg.SMTPHost != "" {
		sender = &mailer.SMTP{Host: cfg.SMTPHost, Port: cfg.SMTPPort, Username: cfg.SMTPUsername,
			Password: cfg.SMTPPassword, From: cfg.MailFrom}
	}
	walletStore := wallet.NewStore(conn)
	goalStore := goals.NewStore(conn, walletStore)
	recurringStore := recurring.NewStore(conn)
	var demoFiller account.DemoFiller
	if cfg.Demo {
		demoFiller = demo.Filler(walletStore, goalStore, recurringStore)
	}
	accountStore := account.NewStore(conn)
	accounts := account.NewHandler(account.Config{
		SecureCookies:     cfg.SecureCookies,
		TrustProxy:        cfg.TrustProxy,
		AllowSignup:       cfg.AllowSignup,
		AttemptsPerMinute: cfg.AuthRateLimit,
		Google:            google,
		Mail:              sender,
		PublicOrigin:      cfg.PublicOrigin,
		AppScheme:         cfg.AndroidPackage,
		Demo:              demoFiller,
		Currency:          wallet.GuessCurrency,
	}, accountStore)
	accounts.Register(mux)
	wallet.NewHandler(walletStore).Register(mux, accounts.RequireUser)
	notifyStore := notify.NewStore(conn)
	notifyService := notify.NewService(notifyStore, walletStore, recurringStore)
	notify.NewHandler(notifyStore, notifyService).Register(mux, accounts.RequireUser)
	widget.NewHandler(walletStore, goalStore).Register(mux, accounts.RequireUser)
	recurringHandler := recurring.NewHandler(recurringStore, walletStore)
	recurringHandler.Register(mux, accounts.RequireUser)
	goals.NewHandler(goalStore).Register(mux, accounts.RequireUser)
	momentService := moments.New(conn, walletStore, goalStore, recurringHandler)
	momentService.Register(mux, accounts.RequireUser)
	mcp.NewHandler(mcp.NewStore(conn), walletStore, goalStore, recurringHandler, notifyService, momentService, mcp.Config{Version: version, PublicOrigin: cfg.PublicOrigin, FormerOrigins: cfg.FormerOrigins, TrustProxy: cfg.TrustProxy}).Register(mux, accounts.RequireUser)

	// Unknown API paths get a JSON 404 rather than the web page.
	mux.Handle("/api/", httpx.HandlerFunc(func(http.ResponseWriter, *http.Request) error {
		return httpx.Errorf(http.StatusNotFound, "not found")
	}))
	mux.Handle("/", webApp(static))

	hourlyWork := []func(context.Context) error{
		accountStore.DeleteExpiredDemos,
		walletStore.EmptyTrash,
		func(ctx context.Context) error { return notifyStore.ForgetUnread(ctx, time.Now()) },
		func(ctx context.Context) error { return goalStore.AddMonthly(ctx, time.Now()) },
	}
	if cfg.FundPricesURL != "" {
		hourlyWork = append(hourlyWork, prices.NewUpdater(conn, cfg.FundPricesURL).Update)
	}
	return &App{accounts: accounts, hourly: hourlyWork, Handler: httpx.Chain(mux,
		httpx.LogRequests,
		httpx.Recover,
		httpx.SecurityHeaders,
		httpx.AllowApp,
		httpx.CheckOrigin(cfg.PublicOrigin),
	)}
}

// health answers 200 when the database is reachable. Docker, load balancers
// and uptime checks all use it.
func health(conn *sql.DB, version string) http.Handler {
	return httpx.HandlerFunc(func(w http.ResponseWriter, r *http.Request) error {
		ctx, cancel := context.WithTimeout(r.Context(), 2*time.Second)
		defer cancel()
		if err := conn.PingContext(ctx); err != nil {
			return httpx.Errorf(http.StatusServiceUnavailable, "database unreachable")
		}
		httpx.WriteJSON(w, http.StatusOK, map[string]string{"status": "ok", "version": version})
		return nil
	})
}

// webApp serves the built web app. The introduction page (landing.html) is
// at /, the privacy policy and how to delete an account at /privacy and
// /delete-account (the Play Store listing links to both), and the
// single-page app (index.html) at /app/: paths under /app/ that
// are not files get index.html, so client-side routes survive a reload. Vite
// puts content-hashed files in assets/, which can be cached for good;
// everything else is revalidated, so a deploy shows up on the next load.
func webApp(static fs.FS) http.Handler {
	files := http.FileServerFS(static)
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodGet && r.Method != http.MethodHead {
			w.Header().Set("Allow", "GET, HEAD")
			httpx.WriteError(w, http.StatusMethodNotAllowed, "method not allowed")
			return
		}
		name := strings.TrimPrefix(path.Clean(r.URL.Path), "/")
		if strings.HasPrefix(name, "assets/") {
			w.Header().Set("Cache-Control", "public, max-age=31536000, immutable")
		} else {
			w.Header().Set("Cache-Control", "no-cache")
		}
		switch {
		case name == "":
			http.ServeFileFS(w, r, static, "landing.html")
		case name == "privacy" || name == "delete-account":
			http.ServeFileFS(w, r, static, name+".html")
		case r.URL.Path == "/app":
			to := "/app/"
			if r.URL.RawQuery != "" {
				to += "?" + r.URL.RawQuery
			}
			http.Redirect(w, r, to, http.StatusMovedPermanently)
		case name == "app" || strings.HasPrefix(name, "app/"):
			http.ServeFileFS(w, r, static, "index.html")
		case path.Ext(name) == "":
			// Not a file, and no page of ours: no directory listings.
			http.NotFound(w, r)
		default:
			files.ServeHTTP(w, r)
		}
	})
}

// assetLinks proves to Android that the app with this package and signing
// key belongs to this site, so it can show the site without browser UI.
func assetLinks(pkg string, fingerprints []string) http.Handler {
	body := []map[string]any{{
		"relation": []string{"delegate_permission/common.handle_all_urls"},
		"target": map[string]any{
			"namespace":                "android_app",
			"package_name":             pkg,
			"sha256_cert_fingerprints": fingerprints,
		},
	}}
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		httpx.WriteJSON(w, http.StatusOK, body)
	})
}
