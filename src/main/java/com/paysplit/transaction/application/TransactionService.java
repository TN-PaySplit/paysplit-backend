package com.paysplit.transaction.application;

import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.account.domain.TransferStatus;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.common.security.MaskingUtils;
import com.paysplit.common.web.ApiException;
import com.paysplit.destination.domain.BeneficiaryEntity;
import com.paysplit.destination.domain.BeneficiaryRepository;
import com.paysplit.destination.domain.BeneficiaryStatus;
import com.paysplit.destination.domain.WalletEntity;
import com.paysplit.destination.domain.WalletRepository;
import com.paysplit.ledger.domain.LedgerAccountEntity;
import com.paysplit.ledger.domain.LedgerAccountRepository;
import com.paysplit.ledger.domain.LedgerAccountType;
import com.paysplit.ledger.domain.LedgerDirection;
import com.paysplit.ledger.domain.LedgerEntryEntity;
import com.paysplit.ledger.domain.LedgerEntryRepository;
import com.paysplit.ledger.domain.LedgerTransactionEntity;
import com.paysplit.ledger.domain.LedgerTransactionRepository;
import com.paysplit.transaction.api.TransactionDtos.ReceiptLedgerLineDto;
import com.paysplit.transaction.api.TransactionDtos.TransactionItemDto;
import com.paysplit.transaction.api.TransactionDtos.TransactionPageResponse;
import com.paysplit.transaction.api.TransactionDtos.TransactionReceiptResponse;
import com.paysplit.transfer.domain.ExternalTransferEntity;
import com.paysplit.transfer.domain.ExternalTransferRepository;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.FontFactory;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TransactionService {

    private static final DateTimeFormatter DATE_TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    private final LedgerAccountRepository ledgerAccountRepository;
    private final LedgerTransactionRepository ledgerTransactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final WalletRepository walletRepository;
    private final BeneficiaryRepository beneficiaryRepository;
    private final ExternalTransferRepository externalTransferRepository;
    private final UserRepository userRepository;
    private final SalaryAccountRepository salaryAccountRepository;

    public TransactionService(
            LedgerAccountRepository ledgerAccountRepository,
            LedgerTransactionRepository ledgerTransactionRepository,
            LedgerEntryRepository ledgerEntryRepository,
            WalletRepository walletRepository,
            BeneficiaryRepository beneficiaryRepository,
            ExternalTransferRepository externalTransferRepository,
            UserRepository userRepository,
            SalaryAccountRepository salaryAccountRepository) {
        this.ledgerAccountRepository = ledgerAccountRepository;
        this.ledgerTransactionRepository = ledgerTransactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.walletRepository = walletRepository;
        this.beneficiaryRepository = beneficiaryRepository;
        this.externalTransferRepository = externalTransferRepository;
        this.userRepository = userRepository;
        this.salaryAccountRepository = salaryAccountRepository;
    }

    @Transactional(readOnly = true)
    public TransactionPageResponse listTransactions(
            UUID userId,
            String scope,
            String status,
            String search,
            LocalDate fromDate,
            LocalDate toDate,
            int page,
            int size) {
        int boundedPage = Math.max(page, 0);
        int boundedSize = Math.min(Math.max(size, 1), 50);

        List<TransactionItemDto> filtered = loadFilteredTransactions(
                userId, scope, status, search, fromDate, toDate);

        long totalInflow = 0L;
        long totalOutflow = 0L;
        for (TransactionItemDto item : filtered) {
            if (item.signedAmountMinor() > 0L) {
                totalInflow += item.signedAmountMinor();
            } else if (item.signedAmountMinor() < 0L) {
                totalOutflow += Math.abs(item.signedAmountMinor());
            }
        }
        long netMinor = totalInflow - totalOutflow;

        int totalElements = filtered.size();
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / boundedSize);
        int fromIdx = Math.min(boundedPage * boundedSize, totalElements);
        int toIdx = Math.min(fromIdx + boundedSize, totalElements);

        return new TransactionPageResponse(
                filtered.subList(fromIdx, toIdx),
                boundedPage,
                boundedSize,
                totalElements,
                totalPages,
                totalInflow,
                totalOutflow,
                netMinor);
    }

    @Transactional(readOnly = true)
    public TransactionReceiptResponse getTransactionReceipt(UUID userId, UUID transactionId) {
        List<LedgerAccountEntity> userAccounts = ledgerAccountRepository.findAllByUserId(userId);
        if (userAccounts.isEmpty()) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND, "TRANSACTION_NOT_FOUND", "Transaction not found");
        }
        List<UUID> userAccountIds = userAccounts.stream().map(LedgerAccountEntity::getId).toList();
        if (!ledgerEntryRepository.existsByTransactionIdAndAccountIdIn(transactionId, userAccountIds)) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND, "TRANSACTION_NOT_FOUND", "Transaction not found");
        }

        LedgerTransactionEntity tx = ledgerTransactionRepository.findById(transactionId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "TRANSACTION_NOT_FOUND", "Transaction not found"));

        List<LedgerEntryEntity> entries =
                ledgerEntryRepository.findAllByTransactionIdOrderByCreatedAtAsc(transactionId);
        Map<UUID, LedgerAccountEntity> accountsById = buildAccountLookup(entries, userAccounts);
        Map<UUID, WalletEntity> walletsById = walletRepository
                .findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(userId)
                .stream()
                .collect(Collectors.toMap(WalletEntity::getId, Function.identity()));
        Map<UUID, BeneficiaryEntity> beneficiariesById = beneficiaryRepository
                .findAllByUserIdAndStatusNotOrderByCreatedAtDesc(userId, BeneficiaryStatus.DELETED)
                .stream()
                .collect(Collectors.toMap(BeneficiaryEntity::getId, Function.identity()));
        Map<UUID, ExternalTransferEntity> transferByHoldTxId = externalTransferRepository
                .findAllByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .collect(Collectors.toMap(
                        ExternalTransferEntity::getHoldLedgerTransactionId,
                        Function.identity(),
                        (a, b) -> a));

        TransactionItemDto summary = mapTransaction(
                tx, entries, walletsById, beneficiariesById, transferByHoldTxId);

        List<ReceiptLedgerLineDto> ledgerLines = entries.stream()
                .map(entry -> {
                    LedgerAccountEntity acct = accountsById.get(entry.getAccountId());
                    String type = acct != null ? acct.getAccountType().name() : "SYSTEM";
                    String label = describeLedgerAccount(acct, walletsById);
                    return new ReceiptLedgerLineDto(
                            label,
                            type,
                            entry.getDirection().name(),
                            entry.getAmountMinor(),
                            entry.getCurrencyCode());
                })
                .toList();

        return new TransactionReceiptResponse(
                summary.id(),
                summary.referenceCode(),
                summary.transactionType(),
                summary.scope(),
                summary.direction(),
                summary.category(),
                summary.title(),
                summary.destinationName(),
                summary.destinationSubtitle(),
                summary.status(),
                summary.amountMinor(),
                summary.signedAmountMinor(),
                summary.feeMinor(),
                summary.currencyCode(),
                tx.getDescription(),
                summary.providerReference(),
                summary.settledAt(),
                summary.createdAt(),
                ledgerLines);
    }

    @Transactional(readOnly = true)
    public byte[] generateReceiptPdf(UUID userId, UUID transactionId) {
        TransactionReceiptResponse receipt = getTransactionReceipt(userId, transactionId);
        UserEntity user = userRepository.findById(userId).orElse(null);
        String holderName = user != null
                ? user.getFirstName() + " " + user.getLastName()
                : "PaySplit Customer";

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 42, 42, 42, 42);
            PdfWriter.getInstance(doc, out);
            doc.open();

            Font brandFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, new Color(31, 100, 147));
            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 14, Color.BLACK);
            Font labelFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, new Color(95, 95, 95));
            Font bodyFont = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.BLACK);
            Font amountFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 20, new Color(20, 67, 98));

            Paragraph header = new Paragraph("PaySplit Transaction Receipt", brandFont);
            header.setSpacingAfter(4f);
            doc.add(header);

            Paragraph sub = new Paragraph(
                    "Reference: " + receipt.referenceCode() + "   |   Status: " + receipt.status(),
                    labelFont);
            sub.setSpacingAfter(14f);
            doc.add(sub);

            Paragraph amountPara = new Paragraph(
                    formatPdfCurrency(receipt.signedAmountMinor(), receipt.currencyCode()),
                    amountFont);
            amountPara.setSpacingAfter(16f);
            doc.add(amountPara);

            PdfPTable detailsTable = new PdfPTable(2);
            detailsTable.setWidthPercentage(100f);
            detailsTable.setWidths(new float[] {35f, 65f});
            detailsTable.setSpacingAfter(16f);

            addKeyValueRow(detailsTable, "Account Holder", holderName, labelFont, bodyFont);
            addKeyValueRow(detailsTable, "Title", receipt.title(), labelFont, bodyFont);
            addKeyValueRow(detailsTable, "Destination", receipt.destinationName(), labelFont, bodyFont);
            addKeyValueRow(detailsTable, "Details", receipt.destinationSubtitle(), labelFont, bodyFont);
            addKeyValueRow(detailsTable, "Category", receipt.category(), labelFont, bodyFont);
            addKeyValueRow(
                    detailsTable,
                    "Fee",
                    formatPdfCurrency(receipt.feeMinor(), receipt.currencyCode()),
                    labelFont,
                    bodyFont);
            addKeyValueRow(
                    detailsTable,
                    "Provider Reference",
                    receipt.providerReference() != null ? receipt.providerReference() : "Internal Ledger",
                    labelFont,
                    bodyFont);
            addKeyValueRow(
                    detailsTable, "Created At", DATE_TIME_FMT.format(receipt.createdAt()), labelFont, bodyFont);
            if (receipt.settledAt() != null) {
                addKeyValueRow(
                        detailsTable,
                        "Settled At",
                        DATE_TIME_FMT.format(receipt.settledAt()),
                        labelFont,
                        bodyFont);
            }
            doc.add(detailsTable);

            Paragraph ledgerTitle = new Paragraph("Double-Entry Ledger Breakdown", titleFont);
            ledgerTitle.setSpacingAfter(8f);
            doc.add(ledgerTitle);

            PdfPTable ledgerTable = new PdfPTable(3);
            ledgerTable.setWidthPercentage(100f);
            ledgerTable.setWidths(new float[] {50f, 20f, 30f});
            addHeaderCell(ledgerTable, "Ledger Account", labelFont);
            addHeaderCell(ledgerTable, "Direction", labelFont);
            addHeaderCell(ledgerTable, "Amount", labelFont);

            for (ReceiptLedgerLineDto line : receipt.ledgerEntries()) {
                addBodyCell(ledgerTable, line.accountLabel(), bodyFont, Element.ALIGN_LEFT);
                addBodyCell(ledgerTable, line.direction(), bodyFont, Element.ALIGN_LEFT);
                addBodyCell(
                        ledgerTable,
                        formatPdfCurrency(line.amountMinor(), line.currencyCode()),
                        bodyFont,
                        Element.ALIGN_RIGHT);
            }
            doc.add(ledgerTable);

            Paragraph footer = new Paragraph(
                    "Generated by PaySplit Ledger Engine. Balances and entries are immutable.",
                    labelFont);
            footer.setSpacingBefore(18f);
            doc.add(footer);

            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "PDF_GENERATION_FAILED",
                    "Unable to generate PDF receipt");
        }
    }

    @Transactional(readOnly = true)
    public byte[] generateStatementCsv(
            UUID userId, LocalDate fromDate, LocalDate toDate, String scope) {
        List<TransactionItemDto> rows =
                loadFilteredTransactions(userId, scope, "ALL", null, fromDate, toDate);

        long totalInflow = 0L;
        long totalOutflow = 0L;
        String currency = "NGN";
        StringBuilder csv = new StringBuilder();
        csv.append("Reference,Date (UTC),Scope,Category,Title,Destination,Details,Status,Amount (Major),Currency\r\n");

        for (TransactionItemDto row : rows) {
            currency = row.currencyCode();
            if (row.signedAmountMinor() > 0L) {
                totalInflow += row.signedAmountMinor();
            } else if (row.signedAmountMinor() < 0L) {
                totalOutflow += Math.abs(row.signedAmountMinor());
            }
            csv.append(csvField(row.referenceCode())).append(',')
                    .append(csvField(DATE_TIME_FMT.format(row.createdAt()))).append(',')
                    .append(csvField(row.scope())).append(',')
                    .append(csvField(row.category())).append(',')
                    .append(csvField(row.title())).append(',')
                    .append(csvField(row.destinationName())).append(',')
                    .append(csvField(row.destinationSubtitle())).append(',')
                    .append(csvField(row.status())).append(',')
                    .append(csvField(formatMajorDecimal(row.signedAmountMinor()))).append(',')
                    .append(csvField(row.currencyCode())).append("\r\n");
        }

        csv.append("\r\n");
        csv.append("Summary,Total Inflow,,,,,,,")
                .append(csvField(formatMajorDecimal(totalInflow)))
                .append(',')
                .append(csvField(currency))
                .append("\r\n");
        csv.append("Summary,Total Outflow,,,,,,,")
                .append(csvField(formatMajorDecimal(totalOutflow)))
                .append(',')
                .append(csvField(currency))
                .append("\r\n");
        csv.append("Summary,Net Movement,,,,,,,")
                .append(csvField(formatMajorDecimal(totalInflow - totalOutflow)))
                .append(',')
                .append(csvField(currency))
                .append("\r\n");

        return csv.toString().getBytes(StandardCharsets.UTF_8);
    }

    @Transactional(readOnly = true)
    public byte[] generateStatementPdf(
            UUID userId, LocalDate fromDate, LocalDate toDate, String scope) {
        List<TransactionItemDto> rows =
                loadFilteredTransactions(userId, scope, "ALL", null, fromDate, toDate);
        UserEntity user = userRepository.findById(userId).orElse(null);
        SalaryAccountEntity salaryAccount = salaryAccountRepository.findByUserId(userId).orElse(null);
        String holderName = user != null
                ? user.getFirstName() + " " + user.getLastName()
                : "PaySplit Customer";
        String currency = user != null ? user.getCurrencyCode() : "NGN";

        long totalInflow = 0L;
        long totalOutflow = 0L;
        for (TransactionItemDto row : rows) {
            if (row.signedAmountMinor() > 0L) {
                totalInflow += row.signedAmountMinor();
            } else if (row.signedAmountMinor() < 0L) {
                totalOutflow += Math.abs(row.signedAmountMinor());
            }
        }

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4, 36, 36, 36, 36);
            PdfWriter.getInstance(doc, out);
            doc.open();

            Font brandFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18, new Color(31, 100, 147));
            Font labelFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9, new Color(95, 95, 95));
            Font bodyFont = FontFactory.getFont(FontFactory.HELVETICA, 9, Color.BLACK);

            Paragraph title = new Paragraph("PaySplit Account Statement", brandFont);
            title.setSpacingAfter(4f);
            doc.add(title);

            String period = (fromDate != null ? fromDate.toString() : "Inception")
                    + " to "
                    + (toDate != null ? toDate.toString() : "Present");
            String maskedSalary = salaryAccount != null
                    ? salaryAccount.getBankName()
                            + " ("
                            + MaskingUtils.maskIdentifier(salaryAccount.getAccountNumber())
                            + ")"
                    : "Not Provisioned";

            Paragraph meta = new Paragraph(
                    "Account Holder: " + holderName + "   |   Salary Account: " + maskedSalary + "\nPeriod: " + period,
                    labelFont);
            meta.setSpacingAfter(12f);
            doc.add(meta);

            PdfPTable summaryTable = new PdfPTable(3);
            summaryTable.setWidthPercentage(100f);
            summaryTable.setSpacingAfter(14f);
            addHeaderCell(summaryTable, "Total Inflow", labelFont);
            addHeaderCell(summaryTable, "Total Outflow / Allocated", labelFont);
            addHeaderCell(summaryTable, "Net Movement", labelFont);
            addBodyCell(summaryTable, formatPdfCurrency(totalInflow, currency), bodyFont, Element.ALIGN_LEFT);
            addBodyCell(summaryTable, formatPdfCurrency(totalOutflow, currency), bodyFont, Element.ALIGN_LEFT);
            addBodyCell(
                    summaryTable,
                    formatPdfCurrency(totalInflow - totalOutflow, currency),
                    bodyFont,
                    Element.ALIGN_LEFT);
            doc.add(summaryTable);

            PdfPTable table = new PdfPTable(5);
            table.setWidthPercentage(100f);
            table.setWidths(new float[] {20f, 18f, 30f, 14f, 18f});
            addHeaderCell(table, "Reference", labelFont);
            addHeaderCell(table, "Date", labelFont);
            addHeaderCell(table, "Destination / Description", labelFont);
            addHeaderCell(table, "Status", labelFont);
            addHeaderCell(table, "Amount", labelFont);

            for (TransactionItemDto row : rows) {
                addBodyCell(table, row.referenceCode(), bodyFont, Element.ALIGN_LEFT);
                addBodyCell(table, DATE_TIME_FMT.format(row.createdAt()), bodyFont, Element.ALIGN_LEFT);
                addBodyCell(
                        table,
                        row.destinationName() + " (" + row.category() + ")",
                        bodyFont,
                        Element.ALIGN_LEFT);
                addBodyCell(table, row.status(), bodyFont, Element.ALIGN_LEFT);
                addBodyCell(
                        table,
                        formatPdfCurrency(row.signedAmountMinor(), row.currencyCode()),
                        bodyFont,
                        Element.ALIGN_RIGHT);
            }
            if (rows.isEmpty()) {
                PdfPCell emptyCell = new PdfPCell(new Phrase("No transactions for this period.", bodyFont));
                emptyCell.setColspan(5);
                emptyCell.setPadding(10f);
                table.addCell(emptyCell);
            }
            doc.add(table);

            doc.close();
            return out.toByteArray();
        } catch (Exception ex) {
            throw new ApiException(
                    HttpStatus.INTERNAL_SERVER_ERROR,
                    "PDF_GENERATION_FAILED",
                    "Unable to generate PDF statement");
        }
    }

    @Transactional(readOnly = true)
    public List<TransactionItemDto> loadFilteredTransactions(
            UUID userId,
            String scope,
            String status,
            String search,
            LocalDate fromDate,
            LocalDate toDate) {
        List<LedgerAccountEntity> userAccounts = ledgerAccountRepository.findAllByUserId(userId);
        if (userAccounts.isEmpty()) {
            return List.of();
        }
        List<UUID> accountIds = userAccounts.stream().map(LedgerAccountEntity::getId).toList();
        List<LedgerTransactionEntity> txs =
                ledgerTransactionRepository.findUserVisibleTransactions(accountIds);
        if (txs.isEmpty()) {
            return List.of();
        }

        List<UUID> txIds = txs.stream().map(LedgerTransactionEntity::getId).toList();
        Map<UUID, List<LedgerEntryEntity>> entriesByTxId = new HashMap<>();
        for (LedgerEntryEntity entry : ledgerEntryRepository.findAllByTransactionIdIn(txIds)) {
            entriesByTxId.computeIfAbsent(entry.getTransactionId(), ignored -> new ArrayList<>())
                    .add(entry);
        }

        Map<UUID, WalletEntity> walletsById = walletRepository
                .findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(userId)
                .stream()
                .collect(Collectors.toMap(WalletEntity::getId, Function.identity()));
        Map<UUID, BeneficiaryEntity> beneficiariesById = beneficiaryRepository
                .findAllByUserIdAndStatusNotOrderByCreatedAtDesc(userId, BeneficiaryStatus.DELETED)
                .stream()
                .collect(Collectors.toMap(BeneficiaryEntity::getId, Function.identity()));
        Map<UUID, ExternalTransferEntity> transferByHoldTxId = externalTransferRepository
                .findAllByUserIdOrderByCreatedAtDesc(userId)
                .stream()
                .collect(Collectors.toMap(
                        ExternalTransferEntity::getHoldLedgerTransactionId,
                        Function.identity(),
                        (a, b) -> a));

        Instant fromInstant = fromDate != null
                ? fromDate.atStartOfDay().toInstant(ZoneOffset.UTC)
                : null;
        Instant toInstant = toDate != null
                ? toDate.plusDays(1L).atStartOfDay().toInstant(ZoneOffset.UTC)
                : null;
        String cleanScope = scope == null ? "ALL" : scope.trim().toUpperCase(Locale.ROOT);
        String cleanStatus = status == null ? "ALL" : status.trim().toUpperCase(Locale.ROOT);
        String cleanSearch = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);

        List<TransactionItemDto> mapped = new ArrayList<>();
        for (LedgerTransactionEntity tx : txs) {
            if (fromInstant != null && tx.getCreatedAt().isBefore(fromInstant)) {
                continue;
            }
            if (toInstant != null && !tx.getCreatedAt().isBefore(toInstant)) {
                continue;
            }
            TransactionItemDto item = mapTransaction(
                    tx,
                    entriesByTxId.getOrDefault(tx.getId(), List.of()),
                    walletsById,
                    beneficiariesById,
                    transferByHoldTxId);
            if (!"ALL".equals(cleanScope) && !cleanScope.equals(item.scope())) {
                continue;
            }
            if (!"ALL".equals(cleanStatus) && !cleanStatus.equals(item.status())) {
                continue;
            }
            if (!cleanSearch.isEmpty()) {
                String haystack = (item.referenceCode()
                        + " "
                        + item.title()
                        + " "
                        + item.destinationName()
                        + " "
                        + item.destinationSubtitle()
                        + " "
                        + item.category()).toLowerCase(Locale.ROOT);
                if (!haystack.contains(cleanSearch)) {
                    continue;
                }
            }
            mapped.add(item);
        }
        return mapped;
    }

    private TransactionItemDto mapTransaction(
            LedgerTransactionEntity tx,
            List<LedgerEntryEntity> entries,
            Map<UUID, WalletEntity> walletsById,
            Map<UUID, BeneficiaryEntity> beneficiariesById,
            Map<UUID, ExternalTransferEntity> transferByHoldTxId) {
        long amountMinor = entries.stream()
                .filter(e -> e.getDirection() == LedgerDirection.CREDIT)
                .mapToLong(LedgerEntryEntity::getAmountMinor)
                .sum();
        String currency = entries.isEmpty() ? "NGN" : entries.getFirst().getCurrencyCode();
        Map<String, Object> meta = tx.getMetadata() == null ? Map.of() : tx.getMetadata();

        return switch (tx.getTransactionType()) {
            case SALARY_DEPOSIT -> {
                String sender = stringMeta(meta, "senderName", "Salary Deposit");
                String providerRef = stringMeta(meta, "providerReference", null);
                yield new TransactionItemDto(
                        tx.getId(),
                        tx.getReferenceCode(),
                        tx.getTransactionType().name(),
                        "SALARY",
                        "IN",
                        "Salary",
                        "Salary from " + sender,
                        sender,
                        "Salary Collection Account",
                        "COMPLETED",
                        amountMinor,
                        amountMinor,
                        0L,
                        currency,
                        providerRef,
                        tx.getCreatedAt(),
                        tx.getCreatedAt());
            }
            case SPLIT_ALLOCATION -> {
                UUID walletId = uuidMeta(meta, "walletId");
                WalletEntity wallet = walletId != null ? walletsById.get(walletId) : null;
                String walletName = wallet != null
                        ? wallet.getName()
                        : stringMeta(meta, "walletName", "Internal Wallet");
                String category = wallet != null ? formatCategory(wallet.getCategory().name()) : "Savings";
                yield new TransactionItemDto(
                        tx.getId(),
                        tx.getReferenceCode(),
                        tx.getTransactionType().name(),
                        "WALLET",
                        "INTERNAL",
                        category,
                        tx.getDescription(),
                        walletName,
                        "Internal Wallet Allocation",
                        "COMPLETED",
                        amountMinor,
                        -amountMinor,
                        0L,
                        currency,
                        null,
                        tx.getCreatedAt(),
                        tx.getCreatedAt());
            }
            case SPLIT_PAYOUT_HOLD -> {
                ExternalTransferEntity transfer = transferByHoldTxId.get(tx.getId());
                UUID benId = uuidMeta(meta, "beneficiaryId");
                BeneficiaryEntity ben = benId != null ? beneficiariesById.get(benId) : null;
                String destName = transfer != null
                        ? transfer.getAccountNameSnapshot()
                        : (ben != null ? ben.getAccountName() : stringMeta(meta, "beneficiaryName", "Beneficiary"));
                String destSub = transfer != null
                        ? transfer.getBankName()
                                + " • "
                                + MaskingUtils.maskIdentifier(transfer.getAccountNumberSnapshot())
                        : (ben != null
                                ? ben.getBankName() + " • " + MaskingUtils.maskIdentifier(ben.getAccountNumber())
                                : "External Beneficiary");
                String category = ben != null ? formatCategory(ben.getCategory()) : "Transfer";
                String status = mapTransferStatus(transfer != null ? transfer.getStatus() : TransferStatus.PENDING);
                String providerRef = transfer != null ? transfer.getProviderReference() : null;
                Instant settledAt = transfer != null ? transfer.getSettledAt() : null;
                yield new TransactionItemDto(
                        tx.getId(),
                        tx.getReferenceCode(),
                        tx.getTransactionType().name(),
                        "BENEFICIARY",
                        "OUT",
                        category,
                        "Transfer to " + destName,
                        destName,
                        destSub,
                        status,
                        amountMinor,
                        -amountMinor,
                        0L,
                        currency,
                        providerRef,
                        settledAt,
                        tx.getCreatedAt());
            }
            case SPLIT_PAYOUT_REVERSED -> {
                yield new TransactionItemDto(
                        tx.getId(),
                        tx.getReferenceCode(),
                        tx.getTransactionType().name(),
                        "BENEFICIARY",
                        "IN",
                        "Reversal",
                        tx.getDescription(),
                        "Salary Account",
                        "Failed payout returned",
                        "REVERSED",
                        amountMinor,
                        amountMinor,
                        0L,
                        currency,
                        null,
                        tx.getCreatedAt(),
                        tx.getCreatedAt());
            }
            case WALLET_MOVE_TO_SALARY -> {
                String walletName = stringMeta(meta, "walletName", "Wallet");
                yield new TransactionItemDto(
                        tx.getId(),
                        tx.getReferenceCode(),
                        tx.getTransactionType().name(),
                        "WALLET",
                        "INTERNAL",
                        "Wallet Move",
                        tx.getDescription(),
                        "Salary Account",
                        "Moved from " + walletName,
                        "COMPLETED",
                        amountMinor,
                        amountMinor,
                        0L,
                        currency,
                        null,
                        tx.getCreatedAt(),
                        tx.getCreatedAt());
            }
            default -> new TransactionItemDto(
                    tx.getId(),
                    tx.getReferenceCode(),
                    tx.getTransactionType().name(),
                    "SALARY",
                    "IN",
                    "Adjustment",
                    tx.getDescription(),
                    "PaySplit Ledger",
                    "Ledger Entry",
                    "COMPLETED",
                    amountMinor,
                    amountMinor,
                    0L,
                    currency,
                    null,
                    tx.getCreatedAt(),
                    tx.getCreatedAt());
        };
    }

    private Map<UUID, LedgerAccountEntity> buildAccountLookup(
            List<LedgerEntryEntity> entries, List<LedgerAccountEntity> userAccounts) {
        Map<UUID, LedgerAccountEntity> map = userAccounts.stream()
                .collect(Collectors.toMap(LedgerAccountEntity::getId, Function.identity()));
        List<UUID> missing = entries.stream()
                .map(LedgerEntryEntity::getAccountId)
                .filter(id -> !map.containsKey(id))
                .distinct()
                .toList();
        if (!missing.isEmpty()) {
            for (LedgerAccountEntity acct : ledgerAccountRepository.findAllById(missing)) {
                map.put(acct.getId(), acct);
            }
        }
        return map;
    }

    private static String describeLedgerAccount(
            LedgerAccountEntity acct, Map<UUID, WalletEntity> walletsById) {
        if (acct == null) {
            return "System Account";
        }
        if (acct.getAccountType() == LedgerAccountType.USER_WALLET && acct.getReferenceId() != null) {
            WalletEntity w = walletsById.get(acct.getReferenceId());
            return w != null ? "Wallet: " + w.getName() : "User Wallet";
        }
        return switch (acct.getAccountType()) {
            case USER_SALARY -> "Salary Collection Account";
            case USER_PENDING_PAYOUT -> "Pending External Payout Hold";
            case PROVIDER_SETTLEMENT -> "Paystack Collection Settlement";
            case PAYOUT_CLEARING -> "External Payout Clearing";
            case PLATFORM_FEE -> "Platform Fee";
            default -> acct.getAccountType().name();
        };
    }

    private static String mapTransferStatus(TransferStatus status) {
        return switch (status) {
            case SUCCESS -> "COMPLETED";
            case INITIATED, PENDING -> "PENDING";
            case RETRYING -> "RETRYING";
            case FAILED -> "FAILED";
            case REVERSED -> "REVERSED";
        };
    }

    private static String stringMeta(Map<String, Object> meta, String key, String fallback) {
        Object val = meta.get(key);
        if (val == null) {
            return fallback;
        }
        String str = String.valueOf(val).trim();
        return str.isEmpty() ? fallback : str;
    }

    private static UUID uuidMeta(Map<String, Object> meta, String key) {
        Object val = meta.get(key);
        if (val == null) {
            return null;
        }
        try {
            return UUID.fromString(String.valueOf(val));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static String formatCategory(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Other";
        }
        String clean = raw.trim().replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(clean.charAt(0)) + clean.substring(1);
    }

    private static String formatMajorDecimal(long minor) {
        long abs = Math.abs(minor);
        String sign = minor < 0L ? "-" : "";
        return String.format(Locale.US, "%s%d.%02d", sign, abs / 100L, abs % 100L);
    }

    private static String formatPdfCurrency(long minor, String currency) {
        long abs = Math.abs(minor);
        String sign = minor < 0L ? "-" : "";
        return String.format(Locale.US, "%s%s %,d.%02d", sign, currency, abs / 100L, abs % 100L);
    }

    /**
     * Escapes RFC-4180 CSV cells and neutralizes spreadsheet formula injection (=, +, -, @, tab, CR).
     */
    public static String csvField(String raw) {
        if (raw == null) {
            return "\"\"";
        }
        String val = raw;
        if (!val.isEmpty()) {
            char first = val.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@'
                    || first == '\t' || first == '\r') {
                if (!val.matches("^-\\d+(\\.\\d+)?$")) {
                    val = "'" + val;
                }
            }
        }
        return "\"" + val.replace("\"", "\"\"") + "\"";
    }

    private static void addKeyValueRow(
            PdfPTable table, String key, String value, Font keyFont, Font valueFont) {
        PdfPCell kCell = new PdfPCell(new Phrase(key, keyFont));
        kCell.setPadding(6f);
        kCell.setBackgroundColor(new Color(247, 249, 252));
        kCell.setBorderColor(new Color(230, 235, 240));
        table.addCell(kCell);

        PdfPCell vCell = new PdfPCell(new Phrase(value != null ? value : "-", valueFont));
        vCell.setPadding(6f);
        vCell.setBorderColor(new Color(230, 235, 240));
        table.addCell(vCell);
    }

    private static void addHeaderCell(PdfPTable table, String text, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(text, font));
        cell.setPadding(7f);
        cell.setBackgroundColor(new Color(235, 246, 254));
        cell.setBorderColor(new Color(215, 228, 240));
        table.addCell(cell);
    }

    private static void addBodyCell(PdfPTable table, String text, Font font, int align) {
        PdfPCell cell = new PdfPCell(new Phrase(text != null ? text : "-", font));
        cell.setPadding(6f);
        cell.setHorizontalAlignment(align);
        cell.setBorderColor(new Color(235, 235, 235));
        table.addCell(cell);
    }
}
