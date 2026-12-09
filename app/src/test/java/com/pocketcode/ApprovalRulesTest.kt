package com.pocketcode

import com.pocketcode.agent.ApprovalRules
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApprovalRulesTest {
    @Test
    fun plainReadOnlyCommandsAreSafe() {
        assertTrue(ApprovalRules.isSafeBash("ls -la", emptyList()))
        assertTrue(ApprovalRules.isSafeBash("git status", emptyList()))
    }

    @Test
    fun envCannotLaunchAnotherProgram() {
        assertFalse(ApprovalRules.isSafeBash("env rm -rf .", emptyList()))
    }

    @Test
    fun ampersandChainsAreSplit() {
        assertFalse(ApprovalRules.isSafeBash("ls & rm -rf .", emptyList()))
    }

    @Test
    fun processSubstitutionIsNotSafe() {
        assertFalse(ApprovalRules.isSafeBash("cat <(rm -rf .)", emptyList()))
    }

    @Test
    fun outputOptionWithPathIsNotSafe() {
        assertFalse(ApprovalRules.isSafeBash("sort --output=/data/x file", emptyList()))
    }
}
