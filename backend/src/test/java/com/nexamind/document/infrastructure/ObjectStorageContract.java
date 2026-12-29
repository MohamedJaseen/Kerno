package com.nexamind.document.infrastructure;

import com.nexamind.document.application.port.out.ObjectStoragePort;
import com.nexamind.shared.DependencyUnavailable;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

interface ObjectStorageContract {
    ObjectStoragePort storage();

    @Test
    default void returnsIndependentCopiesAndDeletesOnlyTheTarget() {
        var store = storage();
        byte[] original = {0, 42, -1};
        store.put("org/a", original, "application/pdf");
        store.put("org/b", new byte[]{7}, "text/plain");
        original[1] = 0;
        store.get("org/a")[0] = 3;
        assertThat(store.get("org/a")).containsExactly(0, 42, -1);
        store.delete("org/a");
        store.delete("org/a");
        assertThatThrownBy(() -> store.get("org/a")).isInstanceOf(DependencyUnavailable.class);
        assertThat(store.get("org/b")).containsExactly(7);
    }

    @Test
    default void interruptedWritesFailWithoutClearingCancellation() {
        var store = storage();
        try {
            Thread.currentThread().interrupt();
            assertThatThrownBy(() -> store.put("org/a", new byte[]{42}, "text/plain"))
                .isInstanceOf(DependencyUnavailable.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
        assertThatThrownBy(() -> store.get("org/a")).isInstanceOf(DependencyUnavailable.class);
    }
}
