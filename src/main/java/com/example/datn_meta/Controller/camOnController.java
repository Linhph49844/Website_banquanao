package com.example.datn_meta.Controller;

import com.example.datn_meta.Repository.PaymentRepository;
import com.example.datn_meta.Service.InvoiceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@RequiredArgsConstructor
@Controller
public class camOnController {

    private final InvoiceService invoiceService;
    private final PaymentRepository paymentsRepo;

    @GetMapping("/thank-you")
    public String thankYou(@RequestParam Long invoiceId, Model model) {
        var invoice = invoiceService.getOrThrow(invoiceId);
        String paymentStatus = "PENDING";
        try {
            var p = paymentsRepo.findByInvoice_Id(invoiceId).orElse(null);
            if (p != null && p.getStatus() != null) {
                paymentStatus = p.getStatus().name().toUpperCase();
            }
        } catch (Exception ignore) {}

        model.addAttribute("invoice", invoice);
        model.addAttribute("paymentStatus", paymentStatus);
        return "App/thanh-you";
    }
}

