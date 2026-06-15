package com.example.datn_meta.Controller;

import com.example.datn_meta.Entity.Invoice;
import com.example.datn_meta.Entity.Payments;
import com.example.datn_meta.Entity.ProductDetail;
import com.example.datn_meta.Repository.PaymentRepository;
import com.example.datn_meta.Repository.ProductDetailRepository;
import com.example.datn_meta.Service.InvoiceService;
import com.example.datn_meta.Service.VNPayService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.math.RoundingMode;
import java.util.Map;

@Controller
@RequiredArgsConstructor
public class PayReturnController {
    private final ProductDetailRepository productDetailRepo;
    private final VNPayService vnPayService;
    private final InvoiceService invoiceService;
    private final PaymentRepository paymentsRepo;

    @GetMapping("/product/{id}/pay-qr")
    public String showProductQr(@PathVariable Long id,
                                @RequestParam(defaultValue = "1") int qty,
                                HttpServletRequest req,
                                Model model) {
        ProductDetail pd = productDetailRepo.findById(id).orElseThrow();
        long unitVnd = pd.getPrice().setScale(0, RoundingMode.HALF_UP).longValueExact();
        long amountVnd = unitVnd * Math.max(1, qty);

        Invoice inv = invoiceService.createQuickInvoice(pd, qty, amountVnd);

        String ip = req.getRemoteAddr();
        if (ip.contains(":")) ip = "127.0.0.1";
        String payUrl = vnPayService.buildPayUrl(inv.getId(), amountVnd, ip);

        model.addAttribute("product", pd);
        model.addAttribute("txnRef", inv.getId());
        model.addAttribute("amountVnd", amountVnd);
        model.addAttribute("payUrl", payUrl);
        return "App/quetMa";
    }

    @GetMapping("/payment/status/{invoiceId}")
    @org.springframework.web.bind.annotation.ResponseBody
    public ResponseEntity<Map<String,String>> status(@PathVariable long invoiceId) {
        var payOpt = paymentsRepo.findByInvoice_Id(invoiceId);
        if (payOpt.isEmpty()) return ResponseEntity.ok(Map.of("status","pending"));

        var st = payOpt.get().getStatus(); // pending | completed | failed | refunded ...
        // chống cache trình duyệt
        return ResponseEntity.ok()
                .header("Cache-Control","no-store, no-cache, must-revalidate, max-age=0")
                .body(Map.of("status", st.name().toLowerCase()));
    }
}

