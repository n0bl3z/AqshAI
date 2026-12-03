package app.receiptai.ui

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.receiptai.R
import app.receiptai.ai.Analyzers
import app.receiptai.core.Prefs
import app.receiptai.data.AppDatabase
import app.receiptai.data.ChatMessage
import app.receiptai.databinding.FragmentChatBinding
import app.receiptai.databinding.ItemChatAiBinding
import app.receiptai.databinding.ItemChatTypingBinding
import app.receiptai.databinding.ItemChatUserBinding
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.shape.ShapeAppearanceModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ChatFragment : Fragment(), MonthAwareFragment {

    private var _b: FragmentChatBinding? = null
    private val b get() = _b!!

    private lateinit var adapter: ChatAdapter
    private var isWaiting = false
    private var loadJob: Job? = null
    private var sendJob: Job? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _b = FragmentChatBinding.inflate(inflater, container, false)
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        adapter = ChatAdapter()
        val lm = LinearLayoutManager(requireContext()).apply {
            stackFromEnd = false
        }
        b.rvChat.layoutManager = lm
        b.rvChat.adapter = adapter

        b.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.menu_clear_chat) {
                confirmClearChat()
                true
            } else {
                false
            }
        }

        b.etChatInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                updateSendButtonState()
            }
        })

        b.etChatInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendCurrentInput()
                true
            } else {
                false
            }
        }

        b.btnSend.setOnClickListener { sendCurrentInput() }

        updateToolbarSubtitle()
        populateSuggestions()
        updateSendButtonState()
        loadHistory(scrollToBottom = true)
    }

    override fun onDestroyView() {
        loadJob?.cancel()
        sendJob?.cancel()
        _b = null
        super.onDestroyView()
    }

    override fun onDataOrMonthChanged() {
        if (_b != null) {
            updateToolbarSubtitle()
            if (!isWaiting) loadHistory(scrollToBottom = false)
        }
    }

    private fun updateToolbarSubtitle() {
        val ctx = context ?: return
        val prefs = Prefs.get(ctx)
        val mode = prefs.getString(Prefs.AI_MODE, Prefs.MODE_LOCAL) ?: Prefs.MODE_LOCAL
        b.toolbar.subtitle = if (mode == Prefs.MODE_API) {
            val model = prefs.getString(Prefs.API_MODEL, Prefs.DEF_API_MODEL).orEmpty().ifBlank { Prefs.DEF_API_MODEL }
            getString(R.string.chat_subtitle_api, model)
        } else {
            getString(R.string.chat_subtitle_local)
        }
    }

    private fun populateSuggestions() {
        val ctx = context ?: return
        b.chipGroupSuggestions.removeAllViews()
        val suggestions = runCatching { Analyzers.chatSuggestions() }.getOrElse { emptyList() }
        for (q in suggestions) {
            val chip = Chip(ctx).apply {
                text = q
                isCheckable = false
                setChipBackgroundColorResource(R.color.bg_surface)
                setChipStrokeColorResource(R.color.outline_subtle)
                chipStrokeWidth = resources.displayMetrics.density
                shapeAppearanceModel = shapeAppearanceModel.toBuilder()
                    .setAllCornerSizes(ShapeAppearanceModel.PILL)
                    .build()
                setTextColor(ContextCompat.getColor(ctx, R.color.text_primary))
                setTextAppearance(R.style.TextAppearance_ReceiptAI_BodyMedium)
                minHeight = (44 * resources.displayMetrics.density).toInt()
                setOnClickListener { sendQuestion(q) }
            }
            b.chipGroupSuggestions.addView(chip)
        }
    }

    private fun updateSendButtonState() {
        val hasText = !b.etChatInput.text?.toString().isNullOrBlank()
        val enabled = hasText && !isWaiting
        b.btnSend.isEnabled = enabled
        b.btnSend.alpha = if (enabled) 1f else 0.45f
    }

    private fun loadHistory(scrollToBottom: Boolean) {
        val ctx = context ?: return
        loadJob?.cancel()
        loadJob = viewLifecycleOwner.lifecycleScope.launch {
            val messages = withContext(Dispatchers.IO) {
                AppDatabase.get(ctx).dao().chat()
            }
            renderMessages(messages, showTyping = isWaiting, scrollToBottom = scrollToBottom)
        }
    }

    private fun renderMessages(messages: List<ChatMessage>, showTyping: Boolean, scrollToBottom: Boolean) {
        val empty = messages.isEmpty() && !showTyping
        b.emptyChatScroll.visibility = if (empty) View.VISIBLE else View.GONE
        b.rvChat.visibility = if (empty) View.GONE else View.VISIBLE
        b.toolbar.menu.findItem(R.id.menu_clear_chat)?.isVisible = !empty

        adapter.submit(messages, showTyping)
        if (scrollToBottom && adapter.itemCount > 0) {
            b.rvChat.post {
                if (_b != null && adapter.itemCount > 0) {
                    b.rvChat.scrollToPosition(adapter.itemCount - 1)
                }
            }
        }
    }

    private fun sendCurrentInput() {
        val text = b.etChatInput.text?.toString().orEmpty().trim()
        if (text.isEmpty() || isWaiting) return
        b.etChatInput.setText("")
        sendQuestion(text)
    }

    private fun sendQuestion(question: String) {
        val ctx = context ?: return
        val trimmed = question.trim()
        if (trimmed.isEmpty() || isWaiting) return

        isWaiting = true
        updateSendButtonState()

        val optimistic = ChatMessage(
            id = -System.currentTimeMillis(),
            fromUser = true,
            text = trimmed,
            timeMillis = System.currentTimeMillis(),
        )
        val previewList = adapter.currentMessages() + optimistic
        renderMessages(previewList, showTyping = true, scrollToBottom = true)

        sendJob?.cancel()
        sendJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                Analyzers.chat(ctx, trimmed)
                val updated = withContext(Dispatchers.IO) {
                    AppDatabase.get(ctx).dao().chat()
                }
                isWaiting = false
                updateSendButtonState()
                renderMessages(updated, showTyping = false, scrollToBottom = true)
            } catch (e: CancellationException) {
                isWaiting = false
                throw e
            } catch (t: Throwable) {
                isWaiting = false
                updateSendButtonState()
                val updated = withContext(Dispatchers.IO) {
                    AppDatabase.get(ctx).dao().chat()
                }
                renderMessages(updated, showTyping = false, scrollToBottom = true)
                val reason = t.localizedMessage?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
                Toast.makeText(ctx, getString(R.string.error_chat_reply, reason), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun confirmClearChat() {
        val ctx = context ?: return
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.dialog_clear_chat_title)
            .setMessage(R.string.dialog_clear_chat_body)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_delete) { _, _ ->
                sendJob?.cancel()
                isWaiting = false
                updateSendButtonState()
                viewLifecycleOwner.lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        AppDatabase.get(ctx).dao().clearChat()
                    }
                    Toast.makeText(ctx, R.string.toast_chat_cleared, Toast.LENGTH_SHORT).show()
                    renderMessages(emptyList(), showTyping = false, scrollToBottom = false)
                }
            }
            .show()
    }

    private class ChatAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private var messages: List<ChatMessage> = emptyList()
        private var showTyping: Boolean = false
        private var animatedCount: Int = 0

        fun currentMessages(): List<ChatMessage> = messages

        fun submit(newMessages: List<ChatMessage>, typing: Boolean) {
            val prevSize = messages.size
            messages = newMessages
            showTyping = typing
            if (newMessages.size < prevSize) {
                animatedCount = newMessages.size
            }
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = messages.size + if (showTyping) 1 else 0

        override fun getItemViewType(position: Int): Int {
            if (showTyping && position == messages.size) return TYPE_TYPING
            return if (messages[position].fromUser) TYPE_USER else TYPE_AI
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                TYPE_USER -> UserVH(ItemChatUserBinding.inflate(inflater, parent, false))
                TYPE_AI -> AiVH(ItemChatAiBinding.inflate(inflater, parent, false))
                else -> TypingVH(ItemChatTypingBinding.inflate(inflater, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (holder) {
                is UserVH -> {
                    val m = messages[position]
                    holder.b.tvMessage.text = m.text
                    holder.b.tvTime.text = Formatters.formatTime(m.timeMillis)
                    animateIfNew(holder.itemView, position)
                }
                is AiVH -> {
                    val m = messages[position]
                    holder.b.tvMessage.text = m.text
                    holder.b.tvTime.text = Formatters.formatTime(m.timeMillis)
                    animateIfNew(holder.itemView, position)
                }
                is TypingVH -> holder.startPulse()
            }
        }

        override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
            if (holder is TypingVH) holder.stopPulse()
            super.onViewRecycled(holder)
        }

        private fun animateIfNew(view: View, position: Int) {
            if (position >= animatedCount) {
                animatedCount = position + 1
                view.animate().cancel()
                view.alpha = 0f
                view.translationY = 8f * view.resources.displayMetrics.density
                view.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(180L)
                    .start()
            } else {
                view.alpha = 1f
                view.translationY = 0f
            }
        }

        private class UserVH(val b: ItemChatUserBinding) : RecyclerView.ViewHolder(b.root)
        private class AiVH(val b: ItemChatAiBinding) : RecyclerView.ViewHolder(b.root)

        private class TypingVH(val b: ItemChatTypingBinding) : RecyclerView.ViewHolder(b.root) {
            private var animSet: AnimatorSet? = null

            fun startPulse() {
                stopPulse()
                if (!Formatters.areAnimationsEnabled(itemView.context)) return
                val dots = listOf(b.dot1, b.dot2, b.dot3)
                val anims = dots.mapIndexed { idx, v ->
                    ObjectAnimator.ofFloat(v, View.ALPHA, 0.25f, 1f, 0.25f).apply {
                        duration = 900L
                        startDelay = idx * 180L
                        repeatCount = ValueAnimator.INFINITE
                    }
                }
                animSet = AnimatorSet().apply {
                    playTogether(anims)
                    start()
                }
            }

            fun stopPulse() {
                animSet?.cancel()
                animSet = null
            }
        }

        companion object {
            private const val TYPE_USER = 0
            private const val TYPE_AI = 1
            private const val TYPE_TYPING = 2
        }
    }
}
