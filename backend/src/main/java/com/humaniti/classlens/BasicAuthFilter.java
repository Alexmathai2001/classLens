package com.humaniti.classlens;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Optional shared-password gate (any username). Enabled when APP_PASSWORD is set - use it on any hosted deployment. */
@Component
public class BasicAuthFilter implements Filter {
    private final String password;

    public BasicAuthFilter(Settings s) { this.password = s.appPassword(); }

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain) throws IOException, ServletException {
        if (password == null || password.isBlank()) { chain.doFilter(req, res); return; }
        var r = (HttpServletRequest) req; var w = (HttpServletResponse) res;
        String h = r.getHeader("Authorization");
        if (h != null && h.startsWith("Basic ")) {
            String cred = new String(Base64.getDecoder().decode(h.substring(6)), StandardCharsets.UTF_8);
            if (cred.substring(cred.indexOf(':') + 1).equals(password)) { chain.doFilter(req, res); return; }
        }
        w.setHeader("WWW-Authenticate", "Basic realm=\"classlens\"");
        w.sendError(401);
    }
}
