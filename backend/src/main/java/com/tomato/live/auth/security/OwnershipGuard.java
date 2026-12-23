package com.tomato.live.auth.security;

import com.tomato.live.auth.entity.Role;
import com.tomato.live.common.exception.ForbiddenException;
import org.springframework.stereotype.Component;

/**
 * Reusable resource ownership checks to prevent horizontal privilege escalation (IDOR).
 * Always compares against the verified JWT principal rather than client-supplied IDs.
 */
@Component
public class OwnershipGuard {

    public void requireRiderSelfOrAdmin(UserPrincipal principal, String riderId) {
        if (principal.role() == Role.ADMIN) {
            return;
        }
        if (principal.role() != Role.RIDER || !principal.actorId().equals(riderId)) {
            throw new ForbiddenException("FORBIDDEN_RIDER_ACCESS", "Cannot access another rider's resource");
        }
    }

    public void requireCustomerSelfOrAdmin(UserPrincipal principal, String customerId) {
        if (principal.role() == Role.ADMIN) {
            return;
        }
        if (principal.role() != Role.CUSTOMER || !principal.actorId().equals(customerId)) {
            throw new ForbiddenException("FORBIDDEN_CUSTOMER_ACCESS", "Cannot access another customer's resource");
        }
    }

    public void requireRestaurantSelfOrAdmin(UserPrincipal principal, String restaurantId) {
        if (principal.role() == Role.ADMIN) {
            return;
        }
        if (principal.role() != Role.RESTAURANT || !principal.actorId().equals(restaurantId)) {
            throw new ForbiddenException("FORBIDDEN_RESTAURANT_ACCESS", "Cannot access another restaurant's resource");
        }
    }
}
