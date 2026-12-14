# High-availability variant used by compose.prod.yml (two API replicas, health-checked).
# The default Caddyfile stays single-upstream so CI can run it without a backend.
{
	admin off
}

{$JUDGE_PUBLIC_ADDRESS} {
	root * /srv
	encode zstd gzip
	header {
		X-Content-Type-Options nosniff
		Referrer-Policy same-origin
		X-Frame-Options DENY
		Content-Security-Policy "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; font-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'"
		Permissions-Policy "camera=(), microphone=(), geolocation=()"
		-Server
	}

	# Private evaluator and operational routes never reach the public API.
	@private path /internal /internal/* /actuator /actuator/* /v3 /v3/* /swagger-ui /swagger-ui/* /swagger-ui.html
	handle @private {
		respond 404
	}
	@backend path /api /api/* /auth /auth/* /oauth2 /oauth2/* /login/oauth2 /login/oauth2/*
	handle @backend {
		header Cache-Control "no-store"
		# One or more space-separated upstreams. With two API replicas a rolling deploy stays
		# invisible: Caddy skips an unhealthy/stopped replica and retries the dial on the other.
		reverse_proxy {$JUDGE_API_UPSTREAM} {
			lb_policy round_robin
			lb_try_duration 15s
			lb_try_interval 250ms
			fail_duration 10s
			health_uri /actuator/health/readiness
			health_interval 5s
			health_timeout 3s
		}
	}
	handle /assets/* {
		header Cache-Control "public, max-age=31536000, immutable"
		file_server
	}
	@page method GET HEAD
	handle @page {
		header Cache-Control "no-cache"
		try_files {path} /index.html
		file_server
	}
	handle {
		respond 405
	}
}
