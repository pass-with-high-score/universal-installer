package app.pwhs.universalinstaller.data.repository

import androidx.lifecycle.SavedStateHandle
import app.pwhs.universalinstaller.domain.model.SessionData
import app.pwhs.universalinstaller.domain.model.SessionProgress
import app.pwhs.universalinstaller.domain.repository.SessionDataRepository
import ru.solrudev.ackpine.resources.ResolvableString
import ru.solrudev.ackpine.session.Progress
import java.util.UUID

private const val SESSIONS_KEY = "SESSIONS"
private const val SESSIONS_PROGRESS_KEY = "SESSIONS_PROGRESS"

class SessionDataRepositoryImpl(private val savedStateHandle: SavedStateHandle) :
    SessionDataRepository {

    private var _sessions: List<SessionData>
        get() = savedStateHandle[SESSIONS_KEY] ?: emptyList()
        set(value) {
            savedStateHandle[SESSIONS_KEY] = value
        }

    private var _sessionsProgress: List<SessionProgress>
        get() = savedStateHandle[SESSIONS_PROGRESS_KEY] ?: emptyList()
        set(value) {
            savedStateHandle[SESSIONS_PROGRESS_KEY] = value
        }

    override val sessions = savedStateHandle.getStateFlow<List<SessionData>>(
        SESSIONS_KEY, emptyList()
    )

    override val sessionsProgress = savedStateHandle.getStateFlow<List<SessionProgress>>(
        SESSIONS_PROGRESS_KEY, emptyList()
    )

    override fun addSessionData(sessionData: SessionData) {
        _sessions = listOf(sessionData) + _sessions
        _sessionsProgress = listOf(SessionProgress(sessionData.id, Progress())) + _sessionsProgress
    }

    override fun removeSessionData(id: UUID) {
        val sessions = _sessions.toMutableList()
        sessions.removeAll { it.id == id }
        _sessions = sessions
        val sessionsProgress = _sessionsProgress.toMutableList()
        sessionsProgress.removeAll { it.id == id }
        _sessionsProgress = sessionsProgress
    }

    override fun updateSessionProgress(id: UUID, progress: Progress) {
        val sessionsProgress = _sessionsProgress.toMutableList()
        val sessionProgressIndex = sessionsProgress.indexOfFirst { it.id == id }
        if (sessionProgressIndex != -1) {
            sessionsProgress[sessionProgressIndex] = SessionProgress(id, progress)
        }
        _sessionsProgress = sessionsProgress
    }

    override fun updateSessionIsCancellable(id: UUID, isCancellable: Boolean) {
        val sessionDataIndex = _sessions.indexOfFirst { it.id == id }
        if (sessionDataIndex == -1) {
            return
        }
        val sessionData = _sessions[sessionDataIndex]
        if (sessionData.isCancellable == isCancellable) {
            return
        }
        val sessions = _sessions.toMutableList()
        sessions[sessionDataIndex] = sessionData.copy(isCancellable = isCancellable)
        _sessions = sessions
    }

    override fun setError(id: UUID, error: ResolvableString) {
        val sessions = _sessions.toMutableList()
        val sessionDataIndex = sessions.indexOfFirst { it.id == id }
        if (sessionDataIndex != -1) {
            val sessionData = sessions[sessionDataIndex]
            sessions[sessionDataIndex] = sessionData.copy(
                error = error,
                stalledWarning = ResolvableString.empty(),
            )
        }
        _sessions = sessions
    }

    override fun setStalledWarning(id: UUID, warning: ResolvableString) {
        val sessions = _sessions.toMutableList()
        val sessionDataIndex = sessions.indexOfFirst { it.id == id }
        if (sessionDataIndex == -1) return
        val sessionData = sessions[sessionDataIndex]
        if (sessionData.stalledWarning == warning) return
        sessions[sessionDataIndex] = sessionData.copy(stalledWarning = warning)
        _sessions = sessions
    }
}