package com.barberplatform.platform.api;

import java.util.List;

public record PageResponse<T>(List<T> items, long total, int page, int size) {
}
