package com.fidegresa.complaint;

import com.fidegresa.complaint.ComplaintService.ComplaintRequest;
import com.fidegresa.complaint.ComplaintService.ComplaintResponse;
import com.fidegresa.publicmenu.PublicRateLimiter;
import com.fidegresa.publicmenu.PublicRateLimiter.Limit;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Libro de Reclamaciones público (enlace del pie de la landing): no requiere sesión. */
@RestController
@RequestMapping("/api/v1/public/complaints")
public class ComplaintController {
    private final ComplaintService service;
    private final PublicRateLimiter limiter;

    public ComplaintController(ComplaintService service, PublicRateLimiter limiter) {
        this.service = service;
        this.limiter = limiter;
    }

    @PostMapping
    public ResponseEntity<ComplaintResponse> submit(@RequestBody(required = false) ComplaintRequest body, HttpServletRequest request) {
        limiter.check(request, Limit.COMPLAINT);
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(service.submit(body));
    }
}
