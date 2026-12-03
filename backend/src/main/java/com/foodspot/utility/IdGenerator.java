package com.foodspot.utility;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.UUID;

public final class IdGenerator {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private IdGenerator() {}

    public static String uuid() {
        return UUID.randomUUID().toString();
    }

    public static String shortId(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    public static String orderNumber() {
        int suffix = 1000 + RANDOM.nextInt(9000);
        return "FS-" + LocalDate.now().format(DATE_FMT) + "-" + suffix + "-" + Integer.toString(RANDOM.nextInt(36 * 36), 36).toUpperCase();
    }

    public static String invoiceNumber() {
        int suffix = 10000 + RANDOM.nextInt(90000);
        return "INV-" + LocalDate.now().format(DATE_FMT) + "-" + suffix;
    }

    public static String reservationCode() {
        int suffix = 100000 + RANDOM.nextInt(900000);
        return "RES-" + suffix;
    }

    public static String secureToken(int byteLength) {
        byte[] bytes = new byte[byteLength];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String numericOtp(int digits) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < digits; i++) {
            sb.append(RANDOM.nextInt(10));
        }
        return sb.toString();
    }
}
