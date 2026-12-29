package com.nexamind.shared;

import java.util.List;
import org.springframework.data.domain.Slice;

public record Results<T>(List<T> items, int page, int size, boolean hasNext) {
    public Results { items = List.copyOf(items); }

    public static <T> Results<T> from(Slice<T> slice) {
        return new Results<>(slice.getContent(), slice.getNumber(), slice.getSize(), slice.hasNext());
    }
}
