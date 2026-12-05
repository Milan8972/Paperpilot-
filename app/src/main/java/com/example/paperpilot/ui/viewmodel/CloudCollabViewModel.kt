package com.example.paperpilot.ui.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.paperpilot.data.firebase.PaperPilotCloudRepository
import com.example.paperpilot.data.firebase.ReviewCommentRecord
import com.example.paperpilot.data.firebase.SharedDocumentRecord
import com.example.paperpilot.data.firebase.SignatureRequestRecord
import com.example.paperpilot.data.firebase.TeamWorkspaceRecord
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface CloudListState<out T> {
    data object Loading : CloudListState<Nothing>
    data class Success<T>(val items: List<T>) : CloudListState<T>
    data class Error(val message: String) : CloudListState<Nothing>
}

class CloudCollabViewModel(
    private val repository: PaperPilotCloudRepository
) : ViewModel() {

    private val _selectedDocId = MutableStateFlow<String?>(null)
    val selectedDocId: StateFlow<String?> = _selectedDocId.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    val sharedDocuments: StateFlow<CloudListState<SharedDocumentRecord>> =
        repository.observeSharedDocuments()
            .map<List<SharedDocumentRecord>, CloudListState<SharedDocumentRecord>> { CloudListState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(CloudListState.Error((fsErr ?: error).message ?: "Unable to load shared documents."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CloudListState.Loading)

    @Suppress("OPT_IN_USAGE")
    val commentsForSelectedDoc: StateFlow<CloudListState<ReviewCommentRecord>> =
        _selectedDocId
            .flatMapLatest { id ->
                if (id.isNullOrBlank()) flowOf(CloudListState.Success(emptyList()))
                else repository.observeComments(id)
                    .map<List<ReviewCommentRecord>, CloudListState<ReviewCommentRecord>> { CloudListState.Success(it) }
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>()
                            .firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                        emit(CloudListState.Error((fsErr ?: error).message ?: "Unable to load review comments."))
                    }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CloudListState.Success(emptyList()))

    val signatureRequests: StateFlow<CloudListState<SignatureRequestRecord>> =
        repository.observeSignatureRequests()
            .map<List<SignatureRequestRecord>, CloudListState<SignatureRequestRecord>> { CloudListState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(CloudListState.Error((fsErr ?: error).message ?: "Unable to load signature requests."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CloudListState.Loading)

    val workspaces: StateFlow<CloudListState<TeamWorkspaceRecord>> =
        repository.observeWorkspaces()
            .map<List<TeamWorkspaceRecord>, CloudListState<TeamWorkspaceRecord>> { CloudListState.Success(it) }
            .catch { error ->
                val fsErr = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && error is CancellationException) throw error
                emit(CloudListState.Error((fsErr ?: error).message ?: "Unable to load team workspaces."))
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), CloudListState.Loading)

    fun selectDocumentForComments(docId: String?) {
        _selectedDocId.value = docId
    }

    fun clearMessage() {
        _actionMessage.value = null
    }

    fun shareDocument(title: String, pageCount: Long, accessMode: String, excerpt: String) {
        viewModelScope.launch {
            val res = repository.createSharedDocument(title, pageCount, accessMode, excerpt)
            _actionMessage.value = res.fold(
                onSuccess = { link -> "Secure review link created: $link" },
                onFailure = { e -> e.localizedMessage ?: "Failed to create share link." }
            )
        }
    }

    fun updateReviewStatus(docId: String, status: String) {
        viewModelScope.launch {
            val res = repository.updateReviewStatus(docId, status)
            _actionMessage.value = res.fold(
                onSuccess = { "Review status updated to $status." },
                onFailure = { e -> e.localizedMessage ?: "Status update failed." }
            )
        }
    }

    fun addComment(parentDoc: SharedDocumentRecord, pageNum: Long, body: String) {
        viewModelScope.launch {
            val res = repository.addReviewComment(parentDoc, pageNum, body)
            _actionMessage.value = res.fold(
                onSuccess = { "Comment posted to Page $pageNum." },
                onFailure = { e -> e.localizedMessage ?: "Failed to post comment." }
            )
        }
    }

    fun createSignatureRequest(title: String, recipientsCsv: String) {
        val list = recipientsCsv.split(",", ";", "\n").map { it.trim() }.filter { it.isNotEmpty() }
        viewModelScope.launch {
            val res = repository.createSignatureRequest(title, list)
            _actionMessage.value = res.fold(
                onSuccess = { "Bulk e-signature request created for ${list.size} recipient(s)." },
                onFailure = { e -> e.localizedMessage ?: "Failed to create signature request." }
            )
        }
    }

    fun recordSignatureProgress(request: SignatureRequestRecord) {
        viewModelScope.launch {
            val res = repository.advanceSignatureRequest(request)
            _actionMessage.value = res.fold(
                onSuccess = { "Updated signature audit status." },
                onFailure = { e -> e.localizedMessage ?: "Failed to update signature request." }
            )
        }
    }

    fun createWorkspace(name: String, description: String) {
        viewModelScope.launch {
            val res = repository.createTeamWorkspace(name, description)
            _actionMessage.value = res.fold(
                onSuccess = { "Team workspace '$name' created." },
                onFailure = { e -> e.localizedMessage ?: "Failed to create workspace." }
            )
        }
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CloudCollabViewModel(PaperPilotCloudRepository(context)) as T
            }
        }
    }
}
