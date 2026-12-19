package dev.caraalink.diagnostics

import java.util.Calendar
import java.util.GregorianCalendar
import org.junit.Assert.assertEquals
import org.junit.Test

class LogNamesTest {

    @Test
    fun theSharedZipCarriesTheAppNameAndTime() {
        val at = GregorianCalendar(2026, Calendar.DECEMBER, 19, 10, 15, 30).time
        assertEquals("CarbitLinkBridge-logs-20261219-101530.zip", DiagnosticLogger.zipName(at))
    }

    @Test
    fun aLogSavedToDownloadsCarriesTheAppName() =
        assertEquals("CarbitLinkBridge-carbitlinkbridge-20261219-101530.log", DiagnosticLogger.downloadName("carbitlinkbridge-20261219-101530.log"))

    @Test
    fun logFilesAreNamedAfterTheApp() {
        val at = GregorianCalendar(2026, Calendar.DECEMBER, 19, 10, 15, 30).time
        assertEquals("carbitlinkbridge-20261219-101530.log", DiagnosticLogger.logFileName(at))
    }
}
