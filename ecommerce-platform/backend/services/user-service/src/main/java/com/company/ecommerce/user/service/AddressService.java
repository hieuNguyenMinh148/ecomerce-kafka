package com.company.ecommerce.user.service;

import com.company.ecommerce.common.exception.ResourceNotFoundException;
import com.company.ecommerce.user.dto.request.AddressRequest;
import com.company.ecommerce.user.dto.response.AddressResponse;
import com.company.ecommerce.user.entity.Address;
import com.company.ecommerce.user.mapper.AddressMapper;
import com.company.ecommerce.user.repository.AddressRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class AddressService {

    private static final int MAX_ADDRESSES = 20;

    private final AddressRepository addresses;
    private final AddressMapper mapper;

    public AddressService(AddressRepository addresses, AddressMapper mapper) {
        this.addresses = addresses;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public List<AddressResponse> list(UUID userId) {
        return addresses.findByUserIdOrderByDefaultAddressDescCreatedAtAsc(userId).stream()
                .map(mapper::toResponse).toList();
    }

    @Transactional
    public AddressResponse create(UUID userId, AddressRequest request) {
        List<Address> existing = addresses.findByUserIdOrderByDefaultAddressDescCreatedAtAsc(userId);
        if (existing.size() >= MAX_ADDRESSES) {
            throw new com.company.ecommerce.common.exception.BusinessException(
                    com.company.ecommerce.common.exception.ErrorCode.BUSINESS_RULE_VIOLATION,
                    "Maximum number of addresses reached");
        }
        Address address = new Address();
        mapper.apply(request, address);
        address.setUserId(userId);
        boolean makeDefault = request.defaultAddress() || existing.isEmpty();
        address.setDefaultAddress(makeDefault);
        if (makeDefault) {
            existing.forEach(other -> other.setDefaultAddress(false));
        }
        return mapper.toResponse(addresses.save(address));
    }

    @Transactional
    public AddressResponse update(UUID userId, UUID addressId, AddressRequest request) {
        Address address = find(userId, addressId);
        boolean wasDefault = address.isDefaultAddress();
        mapper.apply(request, address);
        if (request.defaultAddress() || wasDefault) {
            address.setDefaultAddress(true);
            addresses.findByUserIdOrderByDefaultAddressDescCreatedAtAsc(userId).stream()
                    .filter(other -> !other.getId().equals(addressId))
                    .forEach(other -> other.setDefaultAddress(false));
        }
        return mapper.toResponse(address);
    }

    @Transactional
    public void delete(UUID userId, UUID addressId) {
        Address address = find(userId, addressId);
        boolean wasDefault = address.isDefaultAddress();
        addresses.delete(address);
        if (wasDefault) {
            addresses.findByUserIdOrderByDefaultAddressDescCreatedAtAsc(userId).stream()
                    .filter(other -> !other.getId().equals(addressId))
                    .findFirst()
                    .ifPresent(next -> next.setDefaultAddress(true));
        }
    }

    private Address find(UUID userId, UUID addressId) {
        return addresses.findByIdAndUserId(addressId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Address", addressId));
    }
}
