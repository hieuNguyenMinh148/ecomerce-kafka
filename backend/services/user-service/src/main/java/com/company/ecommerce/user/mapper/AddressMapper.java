package com.company.ecommerce.user.mapper;

import com.company.ecommerce.user.dto.request.AddressRequest;
import com.company.ecommerce.user.dto.response.AddressResponse;
import com.company.ecommerce.user.entity.Address;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring")
public interface AddressMapper {

    AddressResponse toResponse(Address address);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "userId", ignore = true)
    @Mapping(target = "version", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    void apply(AddressRequest request, @MappingTarget Address address);
}
