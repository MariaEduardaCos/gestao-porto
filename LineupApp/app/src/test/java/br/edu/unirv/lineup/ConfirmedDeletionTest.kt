package br.edu.unirv.lineup

import br.edu.unirv.lineup.data.remote.deleteAndConfirm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class ConfirmedDeletionTest {
    @Test fun successfulDeletionDoesNotDependOnAnotherRequest() = runBlocking {
        deleteAndConfirm(delete = {}, stillExists = { error("Não deve consultar após DELETE confirmado") })
    }

    @Test fun lostResponseIsSuccessfulOnlyWhenServerConfirmsAbsence() = runBlocking {
        var attempts = 0
        deleteAndConfirm(delete = { attempts++; throw SocketTimeoutException("timeout") }, stillExists = { false })
        assertEquals(1, attempts)
    }

    @Test fun timeoutDoesNotRepeatDeletionOrReportSuccessForExistingVessel() {
        var attempts = 0
        val failure = assertThrows(IOException::class.java) {
            runBlocking {
                deleteAndConfirm(delete = { attempts++; throw SocketTimeoutException("timeout") }, stillExists = { true })
            }
        }
        assertEquals(1, attempts)
        assertTrue(failure.message!!.contains("Atualizar"))
    }

    @Test fun failedVerificationPreservesUncertainOutcome() {
        val failure = assertThrows(IOException::class.java) {
            runBlocking {
                deleteAndConfirm(delete = { throw SocketTimeoutException("timeout") },
                    stillExists = { throw IOException("offline") })
            }
        }
        assertTrue(failure.message!!.contains("pode ter sido concluída"))
        assertEquals(1, failure.suppressed.size)
    }

    @Test fun cancellationAndRejectedRequestsAreNotTreatedAsDeletion() {
        assertThrows(CancellationException::class.java) {
            runBlocking { deleteAndConfirm(delete = { throw CancellationException() }, stillExists = { false }) }
        }
        assertThrows(IllegalStateException::class.java) {
            runBlocking { deleteAndConfirm(delete = { error("HTTP 409") }, stillExists = { false }) }
        }
    }
}
