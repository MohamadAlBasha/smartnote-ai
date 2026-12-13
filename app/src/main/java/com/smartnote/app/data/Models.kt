package com.smartnote.app.data

import com.google.gson.annotations.SerializedName

// Every field has a default so Gson can build these classes safely.
// Fields the server may send as null are nullable.

data class User(
    val id: String = "",
    val name: String = "",
    val email: String = "",
)

data class AuthResponse(val user: User = User(), val token: String = "")
data class LoginRequest(val email: String, val password: String)
data class RegisterRequest(val name: String, val email: String, val password: String)

data class Subject(
    val id: String = "",
    val name: String = "",
    val color: String? = null,
    @SerializedName("note_count") val noteCount: Int = 0,
)
data class SubjectsResponse(val subjects: List<Subject> = emptyList())

data class Note(
    val id: String = "",
    val title: String = "",
    val topic: String? = null,
    val tags: List<String>? = null,
    val language: String? = null,
    @SerializedName("source_type") val sourceType: String? = null,
    val status: String = "processing",
    val error: String? = null,
    val thumbnail: String? = null,
    val preview: String? = null,
    @SerializedName("image_urls") val imageUrls: List<String>? = null,
    @SerializedName("raw_text") val rawText: String? = null,
    val content: String? = null,
    @SerializedName("ocr_provider") val ocrProvider: String? = null,
    @SerializedName("ocr_confidence") val ocrConfidence: Double? = null,
    @SerializedName("ocr_ms") val ocrMs: Long? = null,
    val summary: String? = null,
    @SerializedName("summary_style") val summaryStyle: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("updated_at") val updatedAt: String? = null,
    @SerializedName("subject_id") val subjectId: String? = null,
    @SerializedName("subject_name") val subjectName: String? = null,
    @SerializedName("subject_color") val subjectColor: String? = null,
) {
    val isProcessing get() = status == "processing"
    val isFailed get() = status == "failed"
}

data class NotesResponse(val notes: List<Note> = emptyList())
data class NoteResponse(val note: Note = Note())

data class TextNoteRequest(val title: String, val content: String, val subjectId: String?)
data class UpdateNoteRequest(val title: String, val content: String, val subjectName: String?)
data class ReprocessRequest(val ocrProvider: String, val languageHint: String?)

data class SummaryRequest(val style: String)
data class SummaryResponse(val summary: String = "", val style: String = "bullets")

data class Claim(val claim: String = "", val supported: Boolean = false)
data class KeyPoint(val point: String = "", val covered: Boolean = false)
data class SummaryEvalDetails(val claims: List<Claim>? = null, val keyPoints: List<KeyPoint>? = null)
data class SummaryEval(
    val rougeL: Double? = null,
    val faithfulness: Double? = null,
    val coverage: Double? = null,
    val details: SummaryEvalDetails? = null,
)

// ---------- Quizzes ----------
data class QuizQuestion(val question: String = "", val options: List<String> = emptyList())
data class Quiz(
    val id: String = "",
    val difficulty: String = "medium",
    val questions: List<QuizQuestion> = emptyList(),
)
data class QuizResponse(val quiz: Quiz = Quiz())
data class QuizListItem(
    val id: String = "",
    val difficulty: String = "medium",
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("question_count") val questionCount: Int = 0,
    @SerializedName("best_score") val bestScore: Int? = null,
)
data class QuizListResponse(val quizzes: List<QuizListItem> = emptyList())
data class CreateQuizRequest(val numQuestions: Int, val difficulty: String)
data class AttemptRequest(val answers: List<Int>)
data class QuestionResult(
    val selected: Int = -1,
    val correct: Boolean = false,
    val answerIndex: Int = 0,
    val explanation: String? = null,
)
data class GradeResult(val score: Int = 0, val total: Int = 0, val results: List<QuestionResult> = emptyList())
data class QuizQuality(
    val keyAgreementRate: Double? = null,
    val answerableRate: Double? = null,
    val ambiguityRate: Double? = null,
    val groundedRate: Double? = null,
)

// ---------- Chat ----------
data class ChatSession(
    val id: String = "",
    @SerializedName("note_id") val noteId: String? = null,
    val title: String = "New chat",
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("note_title") val noteTitle: String? = null,
)
data class SessionsResponse(val sessions: List<ChatSession> = emptyList())
data class SessionResponse(val session: ChatSession = ChatSession())
data class Source(
    val id: String = "",
    val noteId: String = "",
    val title: String? = null,
    val snippet: String? = null,
)
data class ChatMessage(
    val id: String = "",
    val role: String = "user",
    val content: String = "",
    val sources: List<Source>? = null,
)
data class SessionDetail(val session: ChatSession = ChatSession(), val messages: List<ChatMessage> = emptyList())
data class MessagesResponse(val messages: List<ChatMessage> = emptyList())
data class CreateSessionRequest(val noteId: String?)
data class SendMessageRequest(val content: String)

// ---------- Search ----------
data class SearchResult(
    @SerializedName("note_id") val noteId: String = "",
    val title: String? = null,
    val topic: String? = null,
    @SerializedName("subject_name") val subjectName: String? = null,
    @SerializedName("subject_color") val subjectColor: String? = null,
    val snippet: String? = null,
)
data class SearchResponse(val mode: String = "hybrid", val results: List<SearchResult> = emptyList())

// ---------- Evaluation ----------
data class OcrCompareResult(
    val provider: String = "",
    val text: String? = null,
    val cer: Double? = null,
    val wer: Double? = null,
    val latencyMs: Long? = null,
    val error: String? = null,
)
data class OcrCompareResponse(val results: List<OcrCompareResult> = emptyList())
data class OcrStat(
    val provider: String = "",
    @SerializedName("writing_style") val writingStyle: String? = null,
    val language: String? = null,
    val samples: Int = 0,
    @SerializedName("avg_cer") val avgCer: Double? = null,
    @SerializedName("avg_wer") val avgWer: Double? = null,
    @SerializedName("avg_latency_ms") val avgLatencyMs: Long? = null,
)
data class OcrStatsResponse(val stats: List<OcrStat> = emptyList())
data class SummaryStats(
    val samples: Int = 0,
    @SerializedName("avg_faithfulness") val avgFaithfulness: Double? = null,
    @SerializedName("avg_coverage") val avgCoverage: Double? = null,
)
data class SummaryStatsResponse(val stats: SummaryStats? = null)
data class QuizStat(
    val difficulty: String = "",
    val quizzes: Int = 0,
    @SerializedName("avg_grounded") val avgGrounded: Double? = null,
    @SerializedName("avg_key_agreement") val avgKeyAgreement: Double? = null,
    @SerializedName("avg_ambiguity") val avgAmbiguity: Double? = null,
)
data class QuizStatsResponse(val stats: List<QuizStat> = emptyList())
data class EmptyBody(val ok: Boolean = true)
