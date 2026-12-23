package io.github.scooper4711.scrollkeeper.library.rules

import io.github.scooper4711.scrollkeeper.library.ruleCases
import kotlin.test.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory

/** The Apple app's own answers, case by case: `rules.json` is written by its rules, not by hand. */
class RuleCaseTest {
    @TestFactory
    fun theRulesAnswerAsTheAppleAppsDo(): List<DynamicTest> {
        val json = checkNotNull(javaClass.getResource("/rules.json")).readText()
        return ruleCases(json).map { case ->
            DynamicTest.dynamicTest(case.name) {
                assumeTrue(case.skipReason.isEmpty(), case.skipReason)
                assertEquals(case.expected, case.actual())
            }
        }
    }
}
