package com.ishar.mangahero.ui

/** Retry missing-node assertions, but do not hide Compose/Espresso idling failures. */
internal inline fun pollComposeAssertion(assertion: () -> Unit): Boolean {
    return try {
        assertion()
        true
    } catch (_: AssertionError) {
        false
    }
}
