package com.devfalco.nummia.notification;

import java.util.UUID;

/** Um aviso novo entrou no sino da pessoa. */
public record NotificationCreatedEvent(UUID notificationId, UUID userId, String type, String title, String message) {
}
