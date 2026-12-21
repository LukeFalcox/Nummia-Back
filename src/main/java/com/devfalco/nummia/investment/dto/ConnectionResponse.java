package com.devfalco.nummia.investment.dto;

import com.devfalco.nummia.investment.OpenFinanceConnection;

import java.time.Instant;
import java.util.UUID;

/**
 * Instituição conectada pelo Open Finance.
 *
 * @param status UPDATED, UPDATING, LOGIN_ERROR, OUTDATED ou WAITING_USER_INPUT (vindos da Pluggy)
 */
public record ConnectionResponse(UUID id, String institution, String imageUrl, String primaryColor,
                                 String status, String errorMessage, Instant lastSyncedAt,
                                 long investments) {

    public static ConnectionResponse from(OpenFinanceConnection c, long investments) {
        return new ConnectionResponse(c.getId(), c.getInstitution(), c.getImageUrl(), c.getPrimaryColor(),
                c.getStatus(), c.getErrorMessage(), c.getLastSyncedAt(), investments);
    }
}
