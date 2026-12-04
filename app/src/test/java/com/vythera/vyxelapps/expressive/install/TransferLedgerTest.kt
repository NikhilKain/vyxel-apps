package com.vythera.vyxelapps.expressive.install

import com.vythera.vyxelapps.expressive.data.model.AppItem
import com.vythera.vyxelapps.expressive.data.model.SourceId
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class TransferLedgerTest {
    @Test fun dismissingFinishedKeepsAllBusyTransfersAndTheirLabels() {
        val ledger=TransferLedger()
        listOf("connect","download","install","done","failed").forEach {
            ledger.track(AppItem(it,SourceId.FDroid,it))
        }
        ledger.setState("connect",DownloadState.Connecting)
        ledger.setState("download",DownloadState.Downloading(.5f,50,100))
        ledger.setState("install",DownloadState.Installing)
        ledger.setState("done",DownloadState.Installed)
        ledger.setState("failed",DownloadState.Failed("offline"))
        ledger.dismissFinished()
        assertEquals(setOf("connect","download","install"),ledger.states.value.keys-ledger.dismissed.value)
        assertEquals(DownloadState.Installed,ledger.states.value["done"])
        assertEquals("download",ledger.items.value["download"]?.name)
    }
    @Test fun readyFilesAreNotDeletedAndCommittedInstallationsCannotBeCancelled() {
        val file=File.createTempFile("vyxel-ledger-",".apk")
        try {
            val ledger=TransferLedger()
            ledger.setState("ready",DownloadState.Ready(file))
            ledger.dismissFinished()
            assertTrue("ready" in ledger.dismissed.value)
            assertTrue(file.exists())
            assertFalse(DownloadState.Installing.canCancelTransfer())
            assertTrue(DownloadState.Connecting.canCancelTransfer())
        } finally {file.delete()}
    }
    @Test fun sessionMetadataIsBoundedAndDoesNotRetainLargeDescriptions() {
        val ledger=TransferLedger()
        ledger.track(AppItem("active",SourceId.FDroid,"Active",description="large",screenshots=listOf("image"),changelog="notes"))
        ledger.setState("active",DownloadState.Connecting)
        repeat(100) {ledger.track(AppItem("app$it",SourceId.FDroid,"App $it"))}
        assertEquals(80,ledger.items.value.size)
        assertEquals("",ledger.items.value["active"]?.description)
        assertTrue(ledger.items.value["active"]!!.screenshots.isEmpty())
        assertNull(ledger.items.value["active"]?.changelog)
    }
    @Test fun dismissingAResultCannotHideCompletionFromBatchInstallWaiters() = runBlocking {
        val ledger=TransferLedger()
        ledger.setState("batch",DownloadState.Installing)
        val waiter=async(start=CoroutineStart.UNDISPATCHED) {
            withTimeout(2000) {ledger.states.first {it["batch"]==DownloadState.Installed}["batch"]}
        }
        ledger.setState("batch",DownloadState.Installed)
        ledger.dismissFinished()
        assertEquals(DownloadState.Installed,waiter.await())
        assertTrue("batch" in ledger.dismissed.value)
        ledger.track(AppItem("batch",SourceId.FDroid,"Batch app"))
        ledger.setState("batch",DownloadState.Connecting)
        assertFalse("batch" in ledger.dismissed.value)
    }
}
