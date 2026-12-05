package com.kooritea.fcmfix.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The two cgroup fast-freeze entry points differ between ColorOS 16 and 17; hooking the wrong
 * shape would either do nothing or intercept an unrelated method.
 */
public class HansSignatureTest {

    @Test
    public void colorOs16FastFreezeTakesTheUid() {
        assertTrue(HansSignature.isFastFreezeEnter("FastFreezeEnter", "void", new String[]{"int"}));
    }

    @Test
    public void colorOs17FastFreezeTakesTheUidAndPackage() {
        assertTrue(HansSignature.isFastFreezeEnter("fastFreezeEnter", "void",
                new String[]{"int", "java.lang.String"}));
    }

    @Test
    public void mismatchedShapesAreRejected() {
        // Same name, wrong arity: not the entry point we verified.
        assertFalse(HansSignature.isFastFreezeEnter("FastFreezeEnter", "void",
                new String[]{"int", "java.lang.String"}));
        assertFalse(HansSignature.isFastFreezeEnter("fastFreezeEnter", "void", new String[]{"int"}));
        // Returning a value means it is not the void entry point.
        assertFalse(HansSignature.isFastFreezeEnter("FastFreezeEnter", "boolean", new String[]{"int"}));
        // Unknown name.
        assertFalse(HansSignature.isFastFreezeEnter("freezeEnter", "void", new String[]{"int"}));
    }
}
