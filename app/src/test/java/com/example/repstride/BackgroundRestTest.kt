package com.example.repstride
import org.junit.Test
class BackgroundRestTest { @Test fun backgroundRest() { BackgroundRestChecks.cases().forEach { (_,check)->check() } } }
