package com.nexamind.document.presentation;

import com.nexamind.document.application.port.in.ManageDocuments;
import com.nexamind.document.application.port.in.ReadDocuments;
import com.nexamind.document.domain.Entry;
import com.nexamind.document.domain.Upload;
import com.nexamind.shared.Results;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1")
@ConditionalOnProperty(name = "nexamind.pipeline.enabled", havingValue = "true")
class DocumentController {
    private static final String ORG = "X-Organization-Id";
    private static final String COLLECTION = "/knowledge-bases/{base}/documents";
    private final ManageDocuments library;
    private final ReadDocuments queries;
    record Permission(@NotNull Boolean shared) {}

    DocumentController(ManageDocuments library, ReadDocuments queries) {
        this.library = library;
        this.queries = queries;
    }

    @PostMapping(value = COLLECTION, consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    Entry upload(@RequestHeader(ORG) UUID org, @PathVariable UUID base, @RequestPart("file") MultipartFile file)
            throws IOException {
        return library.upload(org, base, file.getOriginalFilename(), file.getBytes());
    }

    @GetMapping(COLLECTION)
    Results<Entry> list(@RequestHeader(ORG) UUID org, @PathVariable UUID base,
                        @RequestParam(defaultValue = "0") @Min(0) @Max(1000000) int page,
                        @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return queries.list(org, base, PageRequest.of(page, size));
    }

    @GetMapping("/documents/{id}")
    Entry get(@RequestHeader(ORG) UUID org, @PathVariable UUID id) {
        return queries.get(org, id);
    }

    @GetMapping("/documents/{id}/download")
    ResponseEntity<byte[]> download(@RequestHeader(ORG) UUID org, @PathVariable UUID id) {
        var result = queries.download(org, id);
        String disposition = ContentDisposition.attachment()
            .filename(result.entry().filename(), StandardCharsets.UTF_8).build().toString();
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, disposition)
            .contentType(MediaType.APPLICATION_OCTET_STREAM).cacheControl(CacheControl.noStore()).body(result.bytes());
    }

    @PatchMapping("/documents/{id}/permissions")
    Entry share(@RequestHeader(ORG) UUID org, @PathVariable UUID id, @Valid @RequestBody Permission change) {
        return library.share(org, id, change.shared());
    }

    @PostMapping("/documents/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    Entry retry(@RequestHeader(ORG) UUID org, @PathVariable UUID id) {
        return library.retry(org, id);
    }

    @DeleteMapping("/documents/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@RequestHeader(ORG) UUID org, @PathVariable UUID id) { library.delete(org, id); }

    @ExceptionHandler(Upload.Invalid.class)
    ProblemDetail invalid(Upload.Invalid ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }
}
