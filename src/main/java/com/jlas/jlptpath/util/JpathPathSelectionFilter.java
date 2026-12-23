package com.jlas.jlptpath.util;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** Carries the path selected on the dashboard through the existing JLPT endpoints. */
@Component
public class JpathPathSelectionFilter extends OncePerRequestFilter {
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.equals("/api/learning/jlpt") && !path.startsWith("/api/learning/jlpt/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String raw = request.getHeader("X-Jpath-Id");
        if (raw == null || raw.isBlank()) raw = request.getParameter("pathId");
        if (raw != null && !raw.isBlank()) {
            try {
                long id = Long.parseLong(raw);
                if (id <= 0) throw new NumberFormatException("pathId");
                JpathPathSelection.set(id);
            } catch (NumberFormatException e) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid JLPT path id");
                return;
            }
        }
        try { chain.doFilter(request, response); }
        finally { JpathPathSelection.clear(); }
    }
}
