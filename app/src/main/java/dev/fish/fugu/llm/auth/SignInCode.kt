package dev.fish.fugu.llm.auth

/** A device sign in code the settings screen shows while it waits for the user. */
interface SignInCode {
    val userCode: String
    val verificationUrl: String
}
