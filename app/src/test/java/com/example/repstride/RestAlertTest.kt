package com.example.repstride
import org.junit.Test
class RestAlertTest { @Test fun restAlerts() { RestAlertChecks.cases().forEach { (_, test) -> test() } } }
