package com.nexamind.retrieval.domain;

public final class RateLimited extends RuntimeException {
    public RateLimited() { super("Question limit reached. Try again later."); }
}
