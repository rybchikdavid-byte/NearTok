package com.neartok.app.presentation.messages

import androidx.lifecycle.ViewModel
import com.neartok.app.data.messages.MessageArchive
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class MessagesViewModel @Inject constructor(
    private val archive: MessageArchive,
) : ViewModel() {
    val messages = archive.messages

    fun delete(id: String) = archive.delete(id)
    fun clear() = archive.clear()
}
