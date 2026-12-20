package com.jlas.auth.enums;

/** Bậc gói học của tài khoản: miễn phí (Free), Plus và Pro. */
public enum PlanTier {
    FREE,
    PLUS,
    PRO;

    public boolean isPaid() {
        return this != FREE;
    }

    public int rank() {
        return ordinal();
    }

    public String labelVi() {
        return switch (this) {
            case FREE -> "Free";
            case PLUS -> "Plus";
            case PRO -> "Pro";
        };
    }
}
