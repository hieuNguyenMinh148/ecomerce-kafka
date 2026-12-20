package com.company.ecommerce.order.client;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public interface ProductClient {

    /** Active products only, keyed by id. A missing key means the product is unknown or no longer sold. */
    Map<UUID, ProductInfo> fetchActive(Collection<UUID> ids);
}
