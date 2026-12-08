package br.edu.unirv.lineup.data.remote

import java.io.IOException

/** A resposta perdida não comprova que o servidor desfez a exclusão. */
internal suspend fun deleteAndConfirm(
    delete: suspend () -> Unit,
    stillExists: suspend () -> Boolean
) {
    try {
        delete()
    } catch (failure: IOException) {
        val exists = try {
            stillExists()
        } catch (checkFailure: IOException) {
            throw UnconfirmedDeletionException(failure).apply { addSuppressed(checkFailure) }
        }
        if (exists) throw UnconfirmedDeletionException(failure)
    }
}

internal class UnconfirmedDeletionException(cause: IOException) : IOException(
    "O servidor demorou a responder. A exclusão pode ter sido concluída. " +
        "Toque Atualizar e confira a lista antes de tentar excluir novamente.", cause
)
