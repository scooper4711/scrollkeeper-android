package io.github.scooper4711.scrollkeeper.library.rules

import io.github.scooper4711.scrollkeeper.library.ruleCases
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory

/** The Apple app's own answers, case by case: `rules.json` is written by its rules, not by hand. */
class RuleCaseTest {
    @TestFactory
    fun theRulesAnswerAsTheAppleAppsDo(): List<DynamicTest> {
        val json = checkNotNull(javaClass.getResource("/rules.json")).readText()
        val cases = ruleCases(json)
        assertTrue(cases.size > FEWEST_CASES, "The table has ${cases.size} cases")
        return cases.map { case ->
            DynamicTest.dynamicTest(case.name) {
                assumeTrue(case.skipReason.isEmpty(), case.skipReason)
                assertEquals(case.expected, case.actual())
            }
        }
    }

    private companion object {
        /** The table only grows. Fewer cases mean that it wasn't read whole. */
        const val FEWEST_CASES = 150
    }
}
