package io.flagship.server.sdk;

import io.flagship.core.events.EventBatch;
import io.flagship.server.domain.Environment;
import io.flagship.server.repo.EnvironmentRepository;
import io.flagship.server.service.EventIngestService;
import io.flagship.server.service.SnapshotService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * The three endpoints the client uses. Each request carries {@code Authorization: Bearer <sdk key>},
 * which identifies the project environment.
 */
@RestController
@RequestMapping("/sdk/v1")
public class SdkController {
    private final EnvironmentRepository environments;
    private final SnapshotService snapshots;
    private final SseHub hub;
    private final EventIngestService ingest;

    public SdkController(EnvironmentRepository environments, SnapshotService snapshots, SseHub hub,
                         EventIngestService ingest) {
        this.environments = environments;
        this.snapshots = snapshots;
        this.hub = hub;
        this.ingest = ingest;
    }

    /** Polling (FR5 fallback). Answers 304 when the client already has the current version. */
    @GetMapping(value = "/snapshot", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> snapshot(@RequestHeader(value = "Authorization", required = false) String auth,
                                           @RequestHeader(value = "If-None-Match", required = false) String ifNoneMatch) {
        Environment env = authenticate(auth);
        SnapshotService.Cached c = snapshots.get(env.getId());
        String etag = "\"" + c.snapshot().version() + "\"";
        if (etag.equals(ifNoneMatch)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(etag).build();
        }
        return ResponseEntity.ok().eTag(etag).cacheControl(CacheControl.noCache()).body(c.json());
    }

    /** Streaming (FR5): the current snapshot at once, then a new one after every change. */
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestHeader(value = "Authorization", required = false) String auth) {
        return hub.subscribe(authenticate(auth).getId());
    }

    @PostMapping(value = "/events", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> events(@RequestHeader(value = "Authorization", required = false) String auth,
                                       @RequestBody EventBatch batch) {
        ingest.ingest(authenticate(auth), batch);
        return ResponseEntity.accepted().build();
    }

    private Environment authenticate(String header) {
        if (header == null || !header.startsWith("Bearer ")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "missing SDK key");
        }
        return environments.findBySdkKey(header.substring(7).trim())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "unknown SDK key"));
    }
}
