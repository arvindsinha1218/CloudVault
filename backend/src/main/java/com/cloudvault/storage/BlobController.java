package com.cloudvault.storage;

import com.cloudvault.common.AppProperties;
import com.cloudvault.common.ApiException;
import com.cloudvault.common.FileNames;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Serves the dev-mode signed URLs. Equivalent to OCI pre-authenticated request endpoints. */
@RestController
@RequestMapping("/api/v1/blob")
@RequiredArgsConstructor
@ConditionalOnProperty(name = "cloudvault.storage.provider", havingValue = "local", matchIfMissing = true)
public class BlobController {
    private final LocalStorageProvider storage;
    private final AppProperties props;

    @PutMapping("/{token}")
    public ResponseEntity<Void> put(@PathVariable String token, HttpServletRequest req) throws IOException {
        LocalStorageProvider.Grant g = storage.verify(token).filter(x -> "PUT".equals(x.op()))
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "URL_EXPIRED", "Upload URL is invalid or expired"));
        try {
            storage.write(g.key(), req.getInputStream(), g.max());
        } catch (IOException e) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "UPLOAD_TOO_LARGE", "Upload exceeds the reserved size");
        }
        return ResponseEntity.ok().build();
    }

    @GetMapping("/{token}")
    public ResponseEntity<InputStreamResource> get(@PathVariable String token) {
        LocalStorageProvider.Grant g = storage.verify(token).filter(x -> "GET".equals(x.op()))
                .orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "URL_EXPIRED", "Download link is invalid or expired"));
        var info = storage.head(g.key()).orElseThrow(() -> ApiException.notFound("Object"));
        boolean inline = "inline".equals(g.disp()) && FileNames.INLINE_SAFE.contains(g.ct());
        ContentDisposition cd = (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(g.fn() == null ? "download" : g.fn(), StandardCharsets.UTF_8).build();
        HttpHeaders h = new HttpHeaders();
        h.setContentDisposition(cd);
        h.setContentType(inline ? MediaType.parseMediaType(g.ct()) : MediaType.APPLICATION_OCTET_STREAM);
        h.setContentLength(info.size());
        h.set("X-Content-Type-Options", "nosniff");
        h.setCacheControl("private, no-store");
        // Only the web app may embed previews (X-Frame-Options is skipped for this path in SecurityConfig).
        String ancestors = "frame-ancestors " + props.publicWebUrl();
        h.set("Content-Security-Policy", inline && !"application/pdf".equals(g.ct())
                ? "sandbox; default-src 'none'; img-src 'self'; media-src 'self'; style-src 'unsafe-inline'; " + ancestors
                : ancestors);
        return new ResponseEntity<>(new InputStreamResource(storage.open(g.key())), h, HttpStatus.OK);
    }
}
