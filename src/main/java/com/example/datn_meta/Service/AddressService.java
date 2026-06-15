package com.example.datn_meta.Service;

import com.example.datn_meta.Entity.Addresses;
import com.example.datn_meta.Entity.Customers;
import com.example.datn_meta.Repository.AddressRepository;
import com.example.datn_meta.Repository.CustomerRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class AddressService {
    private final AddressRepository addressRepo;
    private final CustomerRepository customerRepo;
    
    @Transactional
    public Addresses createForCustomer(Customers customer, String city, String ward, String district, String street, String note, Boolean isDefault) {
        if (Boolean.TRUE.equals(isDefault)) {
            addressRepo.clearDefaultFor(customer);
        }

        boolean first = addressRepo.countByCustomer_Id(customer.getId()) == 0;

        Addresses a = new Addresses();
        a.setCustomer(customer);
        a.setCity(city);
        a.setDistrict(district);
        a.setWard(ward);
        a.setStreet(street);
        a.setNote(note);
        a.setIsDefault(first || Boolean.TRUE.equals(isDefault));

        return addressRepo.save(a);
    }

    @Transactional
    public Addresses saveRecipientAndAddress(Customers customer,
                                             Long addressId,
                                             String name, String phone,
                                             String city, String ward, String district, String street,
                                             String note, boolean isDefault) {
        customer.setName(name);
        customer.setPhone(phone);
        customerRepo.save(customer);

        Addresses addr = (addressId == null)
                ? new Addresses()
                : addressRepo.findByIdAndCustomer_Id(addressId, customer.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Địa chỉ không hợp lệ"));

        addr.setCustomer(customer);
        addr.setCity(city);
        addr.setWard(ward);
        addr.setDistrict(district);
        addr.setStreet(street);
        addr.setNote(note);
        addr.setIsDefault(isDefault);

        addr = addressRepo.save(addr);

        if (isDefault) {
            addressRepo.unsetDefaultForOthers(customer.getId(), addr.getId());
        }
        return addr;
    }
}

