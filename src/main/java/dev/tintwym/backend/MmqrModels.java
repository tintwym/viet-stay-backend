package dev.tintwym.backend;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
record MmqrSettings(
    boolean enabled,
    @Size(max = 120) String merchantName,
    @Size(max = MmqrService.MAX_IMAGE_CHARS) String qrImage,
    @Size(max = 40) String walletLabel,
    @Size(max = 40) String walletPhone,
    @Min(0) @Max(100_000) int mmkPerUsd
) {
    static MmqrSettings empty() {
        return new MmqrSettings(false, "", "", "KBZPay", "", 0);
    }
}

@JsonIgnoreProperties(ignoreUnknown = true)
record MmqrPayment(
    String bookingId,
    String reference,
    long amountMmk,
    int mmkPerUsd,
    /** awaiting | review | rejected | paid */
    String status,
    String transactionId,
    String submittedAt,
    String reviewedAt,
    String reviewedBy,
    String rejectReason,
    String updatedAt
) {}

record MmqrProof(String image) {}

record MmqrGuestView(
    boolean available,
    String status,
    String reference,
    long amountMmk,
    String merchantName,
    String qrImage,
    String walletLabel,
    String walletPhone,
    String transactionId,
    String rejectReason
) {
    static MmqrGuestView unavailable() {
        return new MmqrGuestView(false, "none", null, 0, null, null, null, null, null, null);
    }
}

record MmqrAdminView(
    boolean configured,
    long suggestedMmk,
    MmqrPayment payment,
    String proofImage,
    BookingInquiry booking
) {}

record MmqrProofRequest(
    @NotBlank @Size(min = 4, max = 64) String transactionId,
    @NotBlank @Size(max = MmqrService.MAX_IMAGE_CHARS) String image
) {}

record MmqrAmountRequest(@NotNull @Min(1) @Max(1_000_000_000L) Long amountMmk) {}

record MmqrReviewRequest(
    @NotBlank String action,
    @Size(max = 300) String reason
) {}
