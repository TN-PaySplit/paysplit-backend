package com.paysplit.transaction.api;

import com.paysplit.transaction.api.TransactionDtos.TransactionPageResponse;
import com.paysplit.transaction.api.TransactionDtos.TransactionReceiptResponse;
import com.paysplit.transaction.application.TransactionService;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/transactions")
public class TransactionController {

    private final TransactionService transactionService;

    public TransactionController(TransactionService transactionService) {
        this.transactionService = transactionService;
    }

    @GetMapping
    public TransactionPageResponse listTransactions(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "scope", required = false) String scope,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "search", required = false) String search,
            @RequestParam(name = "from", required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size) {
        return transactionService.listTransactions(
                UUID.fromString(jwt.getSubject()), scope, status, search, from, to, page, size);
    }

    @GetMapping("/{transactionId}")
    public TransactionReceiptResponse getReceipt(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID transactionId) {
        return transactionService.getTransactionReceipt(
                UUID.fromString(jwt.getSubject()), transactionId);
    }

    @GetMapping("/{transactionId}/receipt.pdf")
    public ResponseEntity<byte[]> downloadReceiptPdf(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID transactionId) {
        UUID userId = UUID.fromString(jwt.getSubject());
        TransactionReceiptResponse receipt = transactionService.getTransactionReceipt(userId, transactionId);
        byte[] pdf = transactionService.generateReceiptPdf(userId, transactionId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"paysplit-receipt-" + receipt.referenceCode() + ".pdf\"")
                .body(pdf);
    }

    @GetMapping("/statement.csv")
    public ResponseEntity<byte[]> exportStatementCsv(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "from", required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "scope", required = false) String scope) {
        byte[] csv = transactionService.generateStatementCsv(
                UUID.fromString(jwt.getSubject()), from, to, scope);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8")
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"paysplit-statement.csv\"")
                .body(csv);
    }

    @GetMapping("/statement.pdf")
    public ResponseEntity<byte[]> exportStatementPdf(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "from", required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(name = "to", required = false)
                    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(name = "scope", required = false) String scope) {
        byte[] pdf = transactionService.generateStatementPdf(
                UUID.fromString(jwt.getSubject()), from, to, scope);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"paysplit-statement.pdf\"")
                .body(pdf);
    }
}
