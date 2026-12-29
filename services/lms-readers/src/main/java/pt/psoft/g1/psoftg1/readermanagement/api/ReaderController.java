package pt.psoft.g1.psoftg1.readermanagement.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.security.RolesAllowed;
import jakarta.validation.Valid;
import jakarta.validation.ValidationException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;
import pt.psoft.g1.psoftg1.exceptions.NotFoundException;
import pt.psoft.g1.psoftg1.external.service.ApiNinjasService;
import pt.psoft.g1.psoftg1.readermanagement.model.ReaderDetails;
import pt.psoft.g1.psoftg1.readermanagement.services.CreateReaderRequest;
import pt.psoft.g1.psoftg1.readermanagement.services.ReaderService;
import pt.psoft.g1.psoftg1.readermanagement.services.SearchReadersQuery;
import pt.psoft.g1.psoftg1.readermanagement.services.UpdateReaderRequest;
import pt.psoft.g1.psoftg1.shared.api.ListResponse;
import pt.psoft.g1.psoftg1.shared.services.ConcurrencyService;
import pt.psoft.g1.psoftg1.shared.services.FileStorageService;
import pt.psoft.g1.psoftg1.shared.services.SearchRequest;
import pt.psoft.g1.psoftg1.usermanagement.api.AuthenticatedAccount;
import pt.psoft.g1.psoftg1.usermanagement.model.Role;

@Tag(name = "Readers", description = "Endpoints to manage readers")
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/readers")
class ReaderController {

    private final ReaderService readerService;

    private final ReaderViewMapper readerViewMapper;

    private final ConcurrencyService concurrencyService;

    private final FileStorageService fileStorageService;

    private final ApiNinjasService apiNinjasService;

    @Operation(
            summary =
                    "Gets the reader data if authenticated as Reader or all readers if "
                            + "authenticated as Librarian")
    @ApiResponse(
            description = "Success",
            responseCode = "200",
            content = {
                @Content(
                        mediaType = "application/json",
                        array = @ArraySchema(schema = @Schema(implementation = ReaderView.class)))
            })
    @GetMapping
    public ResponseEntity<?> getData(Authentication authentication) {
        AuthenticatedAccount account = AuthenticatedAccount.from(authentication);
        if (account.librarian()) {
            return ResponseEntity.ok().body(readerViewMapper.toReaderView(readerService.findAll()));
        } else {
            ReaderDetails readerDetails = ownReader(account);
            return ResponseEntity.ok()
                    .eTag(Long.toString(readerDetails.getVersion()))
                    .body(readerViewMapper.toReaderView(readerDetails));
        }
    }

    @Operation(summary = "Gets reader by number")
    @GetMapping(value = "/{year}/{seq}")
    public ResponseEntity<ReaderQuoteView> findByReaderNumber(
            @PathVariable("year") @Parameter(description = "The year of the Reader to find")
                    final Integer year,
            @PathVariable("seq") @Parameter(description = "The sequencial of the Reader to find")
                    final Integer seq) {
        final var readerDetails =
                readerService
                        .findByReaderNumber(year + "/" + seq)
                        .orElseThrow(
                                () ->
                                        new NotFoundException(
                                                "Could not find reader from specified reader number"));
        var readerQuoteView = readerViewMapper.toReaderQuoteView(readerDetails);
        readerQuoteView.setQuote(
                apiNinjasService.getRandomEventFromYearMonth(
                        readerDetails.getBirthDate().getBirthDate().getYear(),
                        readerDetails.getBirthDate().getBirthDate().getMonthValue()));
        return ResponseEntity.ok()
                .eTag(Long.toString(readerDetails.getVersion()))
                .body(readerQuoteView);
    }

    @Operation(summary = "Gets a list of Readers by phoneNumber")
    @GetMapping(params = "phoneNumber")
    public ListResponse<ReaderView> findByPhoneNumber(
            @RequestParam(name = "phoneNumber", required = false) final String phoneNumber) {
        return nonEmpty(readerService.findByPhoneNumber(phoneNumber), phoneNumber);
    }

    @RolesAllowed(Role.LIBRARIAN)
    @GetMapping(params = "name")
    public ListResponse<ReaderView> findByReaderName(@RequestParam("name") final String name) {
        return nonEmpty(readerService.findByName(name), name);
    }

    @Operation(summary = "Gets a reader photo")
    @GetMapping("/{year}/{seq}/photo")
    @ResponseStatus(HttpStatus.OK)
    public ResponseEntity<byte[]> getSpecificReaderPhoto(
            @PathVariable("year") @Parameter(description = "The year of the Reader to find")
                    final Integer year,
            @PathVariable("seq") @Parameter(description = "The sequencial of the Reader to find")
                    final Integer seq,
            Authentication authentication) {
        String readerNumber = year + "/" + seq;
        AuthenticatedAccount account = AuthenticatedAccount.from(authentication);
        if (account.librarian() || ownReader(account).getReaderNumber().equals(readerNumber)) {
            return photoOf(
                    readerService
                            .findByReaderNumber(readerNumber)
                            .orElseThrow(
                                    () ->
                                            new NotFoundException(
                                                    ReaderDetails.class, readerNumber)));
        } else {
            throw new AccessDeniedException(
                    "Reader does not have permission to view another reader's photo");
        }
    }

    @Operation(summary = "Gets a reader photo")
    @GetMapping("/photo")
    @ResponseStatus(HttpStatus.OK)
    public ResponseEntity<byte[]> getReaderOwnPhoto(Authentication authentication) {
        return photoOf(ownReaderOrDenied(authentication));
    }

    @Operation(summary = "Creates a reader")
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ResponseEntity<ReaderView> createReader(@Valid CreateReaderRequest readerRequest)
            throws ValidationException {
        String fileName = fileStorageService.getRequestPhoto(readerRequest.getPhoto());
        ReaderDetails readerDetails = readerService.create(readerRequest, fileName);
        final var newReaderUri =
                ServletUriComponentsBuilder.fromCurrentRequestUri()
                        .pathSegment(readerDetails.getReaderNumber())
                        .build()
                        .toUri();
        return ResponseEntity.created(newReaderUri)
                .eTag(Long.toString(readerDetails.getVersion()))
                .body(readerViewMapper.toReaderView(readerDetails));
    }

    @Operation(summary = "Deletes a reader photo")
    @DeleteMapping("/photo")
    public ResponseEntity<Void> deleteReaderPhoto(Authentication authentication) {
        ReaderDetails readerDetails = ownReaderOrDenied(authentication);
        if (readerDetails.getPhoto() != null) {
            this.fileStorageService.deleteFile(readerDetails.getPhoto().getPhotoFile());
            readerService.removeReaderPhoto(
                    readerDetails.getReaderNumber(), readerDetails.getVersion());
            return ResponseEntity.ok().build();
        } else {
            throw new NotFoundException("Reader has no photo to delete");
        }
    }

    @Operation(summary = "Updates a reader")
    @RolesAllowed(Role.READER)
    @PatchMapping
    public ResponseEntity<ReaderView> updateReader(
            @Valid UpdateReaderRequest readerRequest,
            Authentication authentication,
            final WebRequest request) {
        final String ifMatchValue = request.getHeader(ConcurrencyService.IF_MATCH);
        if (ifMatchValue != null && !ifMatchValue.isEmpty() && !ifMatchValue.equals("null")) {
            String fileName = this.fileStorageService.getRequestPhoto(readerRequest.getPhoto());
            ReaderDetails readerDetails =
                    readerService.update(
                            AuthenticatedAccount.from(authentication).username(),
                            readerRequest,
                            concurrencyService.getVersionFromIfMatchHeader(ifMatchValue),
                            fileName);
            return ResponseEntity.ok()
                    .eTag(Long.toString(readerDetails.getVersion()))
                    .body(readerViewMapper.toReaderView(readerDetails));
        } else {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "You must issue a conditional PATCH using 'if-match'");
        }
    }

    @PostMapping("/search")
    public ListResponse<ReaderView> searchReaders(
            @RequestBody final SearchRequest<SearchReadersQuery> request) {
        final var readerList = readerService.searchReaders(request.getPage(), request.getQuery());
        return new ListResponse<>(readerViewMapper.toReaderView(readerList));
    }

    private ReaderDetails ownReader(AuthenticatedAccount account) {
        return readerService
                .findByUserId(account.username())
                .orElseThrow(() -> new NotFoundException(ReaderDetails.class, account.username()));
    }

    private ReaderDetails ownReaderOrDenied(Authentication authentication) {
        return readerService
                .findByUserId(AuthenticatedAccount.from(authentication).username())
                .orElseThrow(
                        () ->
                                new AccessDeniedException(
                                        "Could not find a valid reader from current auth"));
    }

    private ListResponse<ReaderView> nonEmpty(List<ReaderDetails> readers, String criteria) {
        if (!readers.isEmpty()) {
            return new ListResponse<>(readerViewMapper.toReaderView(readers));
        } else {
            throw new NotFoundException(ReaderDetails.class, criteria);
        }
    }

    private ResponseEntity<byte[]> photoOf(ReaderDetails readerDetails) {
        if (readerDetails.getPhoto() != null) {
            String photoFile = readerDetails.getPhoto().getPhotoFile();
            byte[] image = this.fileStorageService.getFile(photoFile);
            return imageResponse(image, photoFile);
        } else {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).build();
        }
    }

    private ResponseEntity<byte[]> imageResponse(byte[] image, String photoFile) {
        if (image != null) {
            String fileFormat =
                    this.fileStorageService
                            .getExtension(photoFile)
                            .orElseThrow(
                                    () -> new ValidationException("Unable to get file extension"));
            return ResponseEntity.ok()
                    .contentType(
                            fileFormat.equals("png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG)
                    .body(image);
        } else {
            return ResponseEntity.ok().build();
        }
    }
}
