package com.barberplatform.notifications.api;

import java.util.List;

public record NotificationListResponse(List<NotificationDeliveryResponse> items) {
}
