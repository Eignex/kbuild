package com.eignex.kbuild

import org.gradle.api.provider.Property

/** Configuration for the `com.eignex.lint` convention plugin. */
abstract class EignexLintExtension {
    /** Enables lint checks, documentation validation and formatting unless disabled by [EignexBuildExtension.lintEnabled]. */
    abstract val enabled: Property<Boolean>

    /** Whether to include the built-in Eignex Detekt rules. Defaults to `true`. */
    abstract val useEignexConfig: Property<Boolean>

    /** Whether verification tasks should autocorrect. Defaults to `false`; `formatKotlin` always autocorrects. */
    abstract val autoCorrect: Property<Boolean>

    /** Whether HTML reports are generated. Defaults to `true`. */
    abstract val htmlReport: Property<Boolean>

    /** Whether SARIF reports are generated. Defaults to `false`. */
    abstract val sarifReport: Property<Boolean>
}
