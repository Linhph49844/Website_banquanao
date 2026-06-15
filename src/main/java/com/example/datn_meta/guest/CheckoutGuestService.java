//package com.example.datn_meta.guest;
//
//import com.example.datn_meta.Entity.Customers;
//import com.example.datn_meta.Entity.Invoice;
//import com.example.datn_meta.Entity.Users;
//import com.example.datn_meta.Repository.CustomerRepository;
//import com.example.datn_meta.Repository.InvoiceRepository;
//import org.springframework.stereotype.Service;
//
//import java.time.LocalDateTime;
//
//@Service
//public class CheckoutGuestService {
//
//    private final CustomerRepository customersRepository;
//    private final InvoiceRepository invoiceRepository;
//    // + các repo khác: cart, invoiceDetail...
//
//    public CheckoutService(CustomersRepository customersRepository,
//                           InvoiceRepository invoiceRepository) {
//        this.customersRepository = customersRepository;
//        this.invoiceRepository = invoiceRepository;
//    }
//
//    // Đặt hàng cho user đã đăng nhập
//    public Invoice placeOrderForUser(CheckoutForm form, Users user) {
//        Customers customer = customersRepository
//                .findByUser(user)
//                .orElseGet(() -> createCustomerFromUser(user));
//
//        return createAndSaveInvoice(form, customer);
//    }
//
//    // Đặt hàng cho khách không đăng nhập
//    public Invoice placeOrderForGuest(CheckoutForm form) {
//        Customers guest = new Customers();
//        guest.setName(form.getFullName());
//        guest.setEmail(form.getEmail());
//        guest.setPhone(form.getPhone());
//        guest.setAddress(form.getAddress());
//        guest.setStatus(Customers.Status.ACTIVE);
//        guest = customersRepository.save(guest);
//
//        return createAndSaveInvoice(form, guest);
//    }
//
//    private Customers createCustomerFromUser(Users user) {
//        Customers c = new Customers();
//        c.setName(user.getFullName());
//        c.setEmail(user.getEmail());
//        c.setPhone(user.getPhone());
//        c.setAddress(user.getAddress());
//        c.setStatus(Customers.Status.ACTIVE);
//        return customersRepository.save(c);
//    }
//
//    private Invoice createAndSaveInvoice(CheckoutForm form, Customers customer) {
//        Invoice inv = new Invoice();
//        inv.setCustomer(customer);
//        inv.setRecipientName(form.getFullName());
//        inv.setPhone(form.getPhone());
//        inv.setEmail(form.getEmail());
//        inv.setAddress(form.getAddress());
//        inv.setTransactionDate(LocalDateTime.now());
//        // TODO: set tổng tiền, ship, chi tiết đơn hàng...
//        return invoiceRepository.save(inv);
//    }
//}
