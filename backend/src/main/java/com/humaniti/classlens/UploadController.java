package com.humaniti.classlens;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;

/** Chunked upload API used by the web page: create -> PUT chunks -> finish (starts the analysis). */
@RestController
@RequestMapping("/api/uploads")
public class UploadController {
    private final JobService jobs;

    public UploadController(JobService jobs) { this.jobs = jobs; }

    @PostMapping
    public Map<String, String> create() throws IOException {
        return Map.of("uploadId", jobs.createUpload());
    }

    @PutMapping("/{id}/chunks/{index}")
    public ResponseEntity<Void> chunk(@PathVariable String id, @PathVariable int index, HttpServletRequest req) throws IOException {
        jobs.saveChunk(id, index, req.getInputStream());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/finish")
    public Map<String, String> finish(@PathVariable String id, @RequestParam(defaultValue = "0") int count,
                                      @RequestParam(required = false) MultipartFile transcript,
                                      @RequestParam(required = false) String url) throws IOException {
        return Map.of("jobId", jobs.finish(id, count, transcript, url));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> bad(IllegalArgumentException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()));
    }
}
