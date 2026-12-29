package server_test

import (
	"testing"

	"github.com/rudnam/wallet-app/internal/config"
)

func TestAuthFlow(t *testing.T) {
	t.Parallel()
	ts := newTestServer(t)
	c := newClient(t, ts)

	if code := c.do("GET", "/api/me", nil, nil); code != 401 {
		t.Fatalf("me before signup: %d, want 401", code)
	}
	if code := c.do("POST", "/api/signup", map[string]string{"email": "a@example.com", "password": "short"}, nil); code != 400 {
		t.Errorf("short password: %d, want 400", code)
	}
	if code := c.do("POST", "/api/signup", map[string]string{"email": "not-an-email", "password": password}, nil); code != 400 {
		t.Errorf("bad email: %d, want 400", code)
	}
	c.signup("Ada@Example.com")

	var me struct{ Email string }
	if code := c.do("GET", "/api/me", nil, &me); code != 200 || me.Email != "ada@example.com" {
		t.Fatalf("me: %d %q, want 200 and the lower-cased email", code, me.Email)
	}
	if code := c.do("POST", "/api/signup", map[string]string{"email": "ada@example.com", "password": password}, nil); code != 409 {
		t.Errorf("duplicate signup: %d, want 409", code)
	}
	if code := c.do("POST", "/api/logout", nil, nil); code != 204 {
		t.Fatalf("logout: %d", code)
	}
	if code := c.do("GET", "/api/me", nil, nil); code != 401 {
		t.Fatalf("me after logout: %d, want 401", code)
	}

	other := newClient(t, ts)
	if code := other.do("POST", "/api/login", map[string]string{"email": "ada@example.com", "password": "wrong password!"}, nil); code != 401 {
		t.Errorf("wrong password: %d, want 401", code)
	}
	if code := other.do("POST", "/api/login", map[string]string{"email": "nobody@example.com", "password": password}, nil); code != 401 {
		t.Errorf("unknown email: %d, want 401", code)
	}
	if code := c.do("POST", "/api/login", map[string]string{"email": "ADA@example.com", "password": password}, nil); code != 200 {
		t.Fatalf("login: %d", code)
	}
	if code := c.do("GET", "/api/me", nil, nil); code != 200 {
		t.Fatalf("me after login: %d", code)
	}
}

func TestSignupCanBeClosed(t *testing.T) {
	t.Parallel()
	ts := newTestServer(t, func(c *config.Config) { c.AllowSignup = false })
	if code := newClient(t, ts).do("POST", "/api/signup", map[string]string{"email": "a@example.com", "password": password}, nil); code != 403 {
		t.Fatalf("signup while closed: %d, want 403", code)
	}
}

func TestAuthIsRateLimited(t *testing.T) {
	t.Parallel()
	ts := newTestServer(t, func(c *config.Config) { c.AuthRateLimit = 2 })
	c := newClient(t, ts)
	bad := map[string]string{"email": "a@example.com", "password": "wrong password!"}
	for i, want := range []int{401, 401, 429} {
		if code := c.do("POST", "/api/login", bad, nil); code != want {
			t.Fatalf("attempt %d: %d, want %d", i+1, code, want)
		}
	}
}

// An IPv6 connection has a whole /64 to itself, so its addresses share a limit.
func TestAuthLimitCountsAnIPv6NetworkOnce(t *testing.T) {
	t.Parallel()
	ts := newTestServer(t, func(c *config.Config) { c.AuthRateLimit, c.TrustProxy = 2, true })
	c := newClient(t, ts)
	bad := []byte(`{"email":"a@example.com","password":"wrong password!"}`)
	for _, a := range []struct {
		ip   string
		want int
	}{
		{"2001:db8:1:2::1", 401},
		{"2001:db8:1:2::2", 401},
		{"2001:db8:1:2:ffff::3", 429},
		{"2001:db8:1:3::1", 401},
		{"203.0.113.7", 401},
	} {
		if code := c.send("/api/login", "application/json", bad, map[string]string{"X-Forwarded-For": a.ip}, nil); code != a.want {
			t.Errorf("from %s: %d, want %d", a.ip, code, a.want)
		}
	}
}
