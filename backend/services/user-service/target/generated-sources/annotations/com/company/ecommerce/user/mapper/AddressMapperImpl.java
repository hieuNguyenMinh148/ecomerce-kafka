package com.company.ecommerce.user.mapper;

import com.company.ecommerce.user.dto.request.AddressRequest;
import com.company.ecommerce.user.dto.response.AddressResponse;
import com.company.ecommerce.user.entity.Address;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-12-25T11:41:18+0700",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.13.1 (Amazon.com Inc.)"
)
@Component
public class AddressMapperImpl implements AddressMapper {

    @Override
    public AddressResponse toResponse(Address address) {
        if ( address == null ) {
            return null;
        }

        UUID id = null;
        String label = null;
        String recipientName = null;
        String phone = null;
        String addressLine = null;
        String ward = null;
        String district = null;
        String province = null;
        boolean defaultAddress = false;

        id = address.getId();
        label = address.getLabel();
        recipientName = address.getRecipientName();
        phone = address.getPhone();
        addressLine = address.getAddressLine();
        ward = address.getWard();
        district = address.getDistrict();
        province = address.getProvince();
        defaultAddress = address.isDefaultAddress();

        AddressResponse addressResponse = new AddressResponse( id, label, recipientName, phone, addressLine, ward, district, province, defaultAddress );

        return addressResponse;
    }

    @Override
    public void apply(AddressRequest request, Address address) {
        if ( request == null ) {
            return;
        }

        address.setLabel( request.label() );
        address.setRecipientName( request.recipientName() );
        address.setPhone( request.phone() );
        address.setAddressLine( request.addressLine() );
        address.setWard( request.ward() );
        address.setDistrict( request.district() );
        address.setProvince( request.province() );
        address.setDefaultAddress( request.defaultAddress() );
    }
}
