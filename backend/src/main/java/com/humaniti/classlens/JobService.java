package com.humaniti.classlens;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.*;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

@Service
public class JobService {
    public enum Status { RUNNING, DONE, FAILED }
    public record Job(String id, Status status, Assessment assessment, JsonNode evidence, String error) {}

    private static final Pattern ID = Pattern.compile("[a-f0-9]{8}");
    private static final int MAX_CHUNKS = 512;                       // x 32 MB = 16 GB ceiling
    private static final Duration STALE_UPLOAD = Duration.ofHours(2);

    private final Map<String, Job> jobs = new ConcurrentHashMap<>();
    private final WorkerClient worker;
    private final Scorer scorer;
    private final Path uploads;
    // Explicit pool: a self-invoked @Async method would silently run on the request thread.
    private final ExecutorService pool = Executors.newFixedThreadPool(2);

    public JobService(WorkerClient worker, Scorer scorer, Settings s) throws IOException {
        this.worker = worker; this.scorer = scorer;
        this.uploads = Files.createDirectories(Path.of(s.dataDir(), "uploads"));
    }

    // ---- chunked upload (keeps each request small enough for tunnels/proxies that cap body size) ----

    public String createUpload() throws IOException {
        cleanStale();
        String id = UUID.randomUUID().toString().substring(0, 8);
        Files.createDirectories(uploads.resolve(id));
        return id;
    }

    public void saveChunk(String id, int index, InputStream body) throws IOException {
        if (index < 0 || index >= MAX_CHUNKS) throw new IllegalArgumentException("bad chunk index");
        Path dir = dir(id);
        Files.copy(body, dir.resolve(String.format("part-%04d", index)), StandardCopyOption.REPLACE_EXISTING);
    }

    /** Joins the chunks (if any), starts the analysis and returns the job id. */
    public String finish(String id, int count, MultipartFile vtt, String url) throws IOException {
        Path dir = dir(id);
        String videoPath = null, vttPath = null;
        if (count > 0) {
            if (count > MAX_CHUNKS) throw new IllegalArgumentException("too many chunks");
            Path video = dir.resolve("video.mp4");
            try (OutputStream out = Files.newOutputStream(video)) {
                for (int i = 0; i < count; i++) {
                    Path part = dir.resolve(String.format("part-%04d", i));
                    if (!Files.exists(part)) throw new IllegalArgumentException("upload incomplete: missing chunk " + i);
                    Files.copy(part, out);
                    Files.delete(part);
                }
            }
            videoPath = video.toString();
        }
        if (vtt != null && !vtt.isEmpty()) {
            vttPath = dir.resolve("transcript.vtt").toString();
            vtt.transferTo(Path.of(vttPath));
        }
        String link = url == null || url.isBlank() ? null : url;
        if (videoPath == null && link == null) throw new IllegalArgumentException("Provide a recording file or a link");
        return start(id, videoPath, link, vttPath);
    }

    /** Single-request upload (small files, local use, no-JS fallback). */
    public String submit(MultipartFile video, MultipartFile vtt, String url) throws IOException {
        String id = createUpload();
        Path dir = dir(id);
        String videoPath = null, vttPath = null;
        if (video != null && !video.isEmpty()) {
            videoPath = dir.resolve("video.mp4").toString();
            video.transferTo(Path.of(videoPath));
        }
        if (vtt != null && !vtt.isEmpty()) {
            vttPath = dir.resolve("transcript.vtt").toString();
            vtt.transferTo(Path.of(vttPath));
        }
        String link = url == null || url.isBlank() ? null : url;
        if (videoPath == null && link == null) throw new IllegalArgumentException("Provide a recording file or a link");
        return start(id, videoPath, link, vttPath);
    }

    private String start(String id, String videoPath, String url, String vttPath) {
        jobs.put(id, new Job(id, Status.RUNNING, null, null, null));
        pool.submit(() -> run(id, videoPath, url, vttPath));
        return id;
    }

    private void run(String id, String videoPath, String url, String vttPath) {
        try {
            JsonNode ev = worker.analyze(videoPath, url, vttPath);
            jobs.put(id, new Job(id, Status.DONE, scorer.assess(ev), ev, null));
        } catch (Exception e) {
            jobs.put(id, new Job(id, Status.FAILED, null, null, e.getMessage()));
        } finally {
            // recordings are confidential: delete the upload as soon as it has been analysed
            deleteQuietly(uploads.resolve(id));
        }
    }

    public Job get(String id) { return jobs.get(id); }

    private Path dir(String id) {
        if (id == null || !ID.matcher(id).matches()) throw new IllegalArgumentException("bad upload id");
        Path d = uploads.resolve(id);
        if (!Files.isDirectory(d)) throw new IllegalArgumentException("unknown upload");
        return d;
    }

    /** Abandoned uploads (browser closed mid-way) must not linger: they are confidential recordings. */
    private void cleanStale() {
        try (var s = Files.list(uploads)) {
            s.filter(p -> {
                try { return Files.getLastModifiedTime(p).toInstant().isBefore(Instant.now().minus(STALE_UPLOAD)); }
                catch (IOException e) { return false; }
            }).forEach(JobService::deleteQuietly);
        } catch (IOException ignored) {}
    }

    private static void deleteQuietly(Path dir) {
        try (var s = Files.walk(dir)) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException ignored) {}
    }
}
