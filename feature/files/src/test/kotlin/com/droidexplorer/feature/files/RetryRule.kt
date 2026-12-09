package com.droidexplorer.feature.files

import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Runs a test again (up to [times]) when it fails. Only for the few UI tests that wait on a background job in the
 * simulated Android environment, where the hand-over back to the main thread sometimes stalls; the same code
 * has its real checks in plain unit tests. A test that fails every time still fails.
 */
class RetryRule(private val times: Int = 3) : TestRule {
    override fun apply(base: Statement, description: Description) = object : Statement() {
        override fun evaluate() {
            var last: Throwable? = null
            repeat(times) {
                try { base.evaluate(); return } catch (t: Throwable) { last = t }
            }
            throw last!!
        }
    }
}
