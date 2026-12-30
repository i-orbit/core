package com.inmaytide.orbit.core;

import com.inmaytide.orbit.framework.core.enums.BusinessDescriptor;

/** Business object codes published by core. */
public enum CoreBusinessType implements BusinessDescriptor {
    DICTIONARY(Codes.DICTIONARY),
    OPERATION_LOG(Codes.OPERATION_LOG),
    SYSTEM_PROPERTY(Codes.SYSTEM_PROPERTY),
    TASK("TASK"),
    FILE("FILE");

    /** Java annotations require compile-time constants and cannot call getCode(). */
    public static final class Codes {
        public static final String DICTIONARY = "DICTIONARY";
        public static final String OPERATION_LOG = "OPERATION_LOG";
        public static final String SYSTEM_PROPERTY = "SYSTEM_PROPERTY";

        private Codes() {}
    }

    private final String code;

    /** Binds the stable code used by audit annotations to this object type. */
    CoreBusinessType(String code) {
        this.code = code;
    }

    /** Returns the dictionary code used on the wire. */
    @Override
    public String getCode() {
        return code;
    }
}
