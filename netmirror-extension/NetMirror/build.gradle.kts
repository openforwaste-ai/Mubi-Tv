// Prints the resolved runtime classpath (one jar path per line) so CI can
// bundle the non-host-provided jars (Jackson) into the .cs3 dex with d8.
tasks.register("printRuntimeClasspath") {
    doLast {
        val conf = configurations.findByName("releaseRuntimeClasspath")
            ?: configurations.named("runtimeClasspath").get()
        conf.files.forEach { println(it.absolutePath) }
    }
}
