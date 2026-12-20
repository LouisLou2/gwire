package dev.gwire.core

import dev.gwire.core.analysis.rules.ConfigurationFilter
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ConfigurationFilterTest {
    @Test
    fun `infers active variant prefix from Android and JVM requested tasks`() {
        assertEquals("demoDebug", ConfigurationFilter.inferActiveVariantPrefix(listOf(":app:assembleDemoDebug")))
        assertEquals("prodRelease", ConfigurationFilter.inferActiveVariantPrefix(listOf(":app:assembleProdRelease")))
        assertEquals("demoDebug", ConfigurationFilter.inferActiveVariantPrefix(listOf(":app:compileDemoDebugKotlin")))
        assertEquals("debug", ConfigurationFilter.inferActiveVariantPrefix(listOf(":app:assembleDebug")))
        assertEquals(
            "demoDebug",
            ConfigurationFilter.inferActiveVariantPrefix(listOf(":app:assembleDemoDebug", ":core:model:jar"))
        )

        assertNull(ConfigurationFilter.inferActiveVariantPrefix(listOf(":gwire-cli:installDist")))
        assertNull(ConfigurationFilter.inferActiveVariantPrefix(listOf(":build")))
        assertNull(
            ConfigurationFilter.inferActiveVariantPrefix(
                listOf(":app:assembleDemoDebug", ":app:assembleProdRelease")
            )
        )
    }

    @Test
    fun `partitions 40+ variant configs into primary signal and secondary noise`() {
        val rawConfigs = listOf(
            "implementation",
            "api",
            "demoDebugCompileClasspath",
            "demoDebugRuntimeClasspath",
            "demoDebugRuntimeElements",
            "demoDebugApiElements",
            "demoDebugLintChecksClasspath",
            "demoDebugUnitTestCompileClasspath",
            "demoDebugAndroidTestCompileClasspath",
            "demoReleaseCompileClasspath",
            "demoReleaseRuntimeClasspath",
            "demoBenchmarkReleaseCompileClasspath",
            "prodDebugCompileClasspath",
            "prodReleaseRuntimeClasspath",
            "prodDebugUnitTestCompileClasspath"
        )

        val partitioned = ConfigurationFilter.partition(rawConfigs, "demoDebug")
        assertEquals(
            listOf(
                "api",
                "implementation",
                "demoDebugApiElements",
                "demoDebugCompileClasspath",
                "demoDebugRuntimeClasspath",
                "demoDebugRuntimeElements"
            ),
            partitioned.primaryConfigs
        )
        assertTrue("demoDebugLintChecksClasspath" in partitioned.secondaryConfigs)
        assertTrue("demoDebugUnitTestCompileClasspath" in partitioned.secondaryConfigs)
        assertTrue("demoDebugAndroidTestCompileClasspath" in partitioned.secondaryConfigs)
        assertTrue("prodReleaseRuntimeClasspath" in partitioned.secondaryConfigs)
        assertEquals(rawConfigs.size, partitioned.primaryConfigs.size + partitioned.secondaryConfigs.size)
    }

    @Test
    fun `partitions pure JVM configurations when active variant is null`() {
        val rawConfigs = listOf(
            "implementation",
            "compileClasspath",
            "runtimeClasspath",
            "testCompileClasspath",
            "testRuntimeClasspath"
        )

        val partitioned = ConfigurationFilter.partition(rawConfigs, null)
        assertEquals(listOf("implementation", "compileClasspath", "runtimeClasspath"), partitioned.primaryConfigs)
        assertEquals(listOf("testCompileClasspath", "testRuntimeClasspath"), partitioned.secondaryConfigs)
    }
}
