package io.github.teoang.haltnow.core

/**
 * Words and places that are the user's own: names of profiles and places, websites, coordinates.
 * While Diagnostic mode is on nothing HaltNow shows may have them, so the app doesn't compile when it
 * reads one without saying so. To show one use `Shown`, which knows when to hide it, and to log one
 * [DiagnosticText]. Opt in only where it's stored, compared or sent to Android.
 */
@RequiresOptIn("The user's own: show it with Shown, log it with DiagnosticText.", RequiresOptIn.Level.ERROR)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.PROPERTY, AnnotationTarget.FUNCTION)
annotation class UsersOwn
