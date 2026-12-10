package com.example.repstride
import org.junit.Test
class RunningHistoryTest {
    @Test fun historyAndRevisionLogic() { RunningHistoryChecks.cases().forEach { (name,check)-> try { check() } catch(e:Throwable) { throw AssertionError(name,e) } } }
}
