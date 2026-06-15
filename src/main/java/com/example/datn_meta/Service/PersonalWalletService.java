package com.example.datn_meta.Service;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

@Service
@RequiredArgsConstructor
public class PersonalWalletService {

    @Value("${e_wallet.vietqr.bankBin:}")
    private String bankBin;
    @Value("${e_wallet.vietqr.bankSlug:}")
    private String bankSlug;
    @Value("${e_wallet.vietqr.accountNo}")
    private String accountNo;
    @Value("${e_wallet.vietqr.accountName}")
    private String accountName;

    private static final SecureRandom RND = new SecureRandom();

    public String genPayCode(String invoiceCode) {
//        final String dict = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
//        StringBuilder sb = new StringBuilder(6);
//        for (int i = 0; i < 6; i++) sb.append(dict.charAt(RND.nextInt(dict.length())));
//        return "INV" + invoiceId + "-" + sb;
        return invoiceCode;
    }

    public String buildQrUrl(long amountVnd, String payCode) {
        if (accountNo == null || accountNo.isBlank()) {
            throw new IllegalStateException("e_wallet.vietqr.accountNo không được để trống");
        }
        if (accountName == null || accountName.isBlank()) {
            throw new IllegalStateException("e_wallet.vietqr.accountName không được để trống");
        }

        String bankPart = (bankBin != null && !bankBin.isBlank())
                ? bankBin
                : (bankSlug != null && !bankSlug.isBlank() ? bankSlug : "970436");

        String addInfo = URLEncoder.encode(payCode, StandardCharsets.UTF_8);
        String accName = URLEncoder.encode(accountName, StandardCharsets.UTF_8);

        String qrUrl = "https://img.vietqr.io/image/"
                + bankPart + "-" + accountNo + "-qr_only.png"
                + "?amount=" + amountVnd
                + "&addInfo=" + addInfo
                + "&accountName=" + accName;

        System.out.println("[VIETQR] BankBin=" + bankBin +
                ", AccountNo=" + accountNo +
                ", AccountName=" + accountName +
                ", Amount=" + amountVnd +
                ", PayCode=" + payCode +
                ", QRUrl=" + qrUrl);

        return qrUrl;
    }
}

