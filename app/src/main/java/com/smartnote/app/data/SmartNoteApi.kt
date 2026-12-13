package com.smartnote.app.data

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/** Mirrors the Express routes in backend/src/routes. */
interface SmartNoteApi {
    // Auth
    @POST("api/auth/login") suspend fun login(@Body body: LoginRequest): AuthResponse
    @POST("api/auth/register") suspend fun register(@Body body: RegisterRequest): AuthResponse

    // Subjects
    @GET("api/subjects") suspend fun subjects(): SubjectsResponse

    // Notes
    @GET("api/notes") suspend fun notes(@Query("subjectId") subjectId: String? = null): NotesResponse
    @GET("api/notes/{id}") suspend fun note(@Path("id") id: String): NoteResponse

    @Multipart
    @POST("api/notes")
    suspend fun uploadNote(
        @Part files: List<MultipartBody.Part>,
        @Part("title") title: RequestBody,
        @Part("ocrProvider") ocrProvider: RequestBody,
        @Part("languageHint") languageHint: RequestBody?,
        @Part("subjectId") subjectId: RequestBody?,
    ): NoteResponse

    @POST("api/notes/text") suspend fun createTextNote(@Body body: TextNoteRequest): NoteResponse
    @PUT("api/notes/{id}") suspend fun updateNote(@Path("id") id: String, @Body body: UpdateNoteRequest): NoteResponse
    @DELETE("api/notes/{id}") suspend fun deleteNote(@Path("id") id: String)
    @POST("api/notes/{id}/reprocess") suspend fun reprocess(@Path("id") id: String, @Body body: ReprocessRequest): NoteResponse
    @POST("api/notes/{id}/summary") suspend fun summarize(@Path("id") id: String, @Body body: SummaryRequest): SummaryResponse

    // Quizzes
    @GET("api/notes/{id}/quizzes") suspend fun quizzes(@Path("id") noteId: String): QuizListResponse
    @POST("api/notes/{id}/quizzes") suspend fun createQuiz(@Path("id") noteId: String, @Body body: CreateQuizRequest): QuizResponse
    @GET("api/quizzes/{id}") suspend fun quiz(@Path("id") id: String): QuizResponse
    @POST("api/quizzes/{id}/attempts") suspend fun submitQuiz(@Path("id") id: String, @Body body: AttemptRequest): GradeResult
    @POST("api/quizzes/{id}/evaluate") suspend fun evaluateQuiz(@Path("id") id: String, @Body body: EmptyBody = EmptyBody()): QuizQuality

    // Chat
    @GET("api/chat/sessions") suspend fun chatSessions(@Query("noteId") noteId: String? = null): SessionsResponse
    @POST("api/chat/sessions") suspend fun createChatSession(@Body body: CreateSessionRequest): SessionResponse
    @GET("api/chat/sessions/{id}") suspend fun chatSession(@Path("id") id: String): SessionDetail
    @POST("api/chat/sessions/{id}/messages") suspend fun sendMessage(@Path("id") id: String, @Body body: SendMessageRequest): MessagesResponse
    @DELETE("api/chat/sessions/{id}") suspend fun deleteChatSession(@Path("id") id: String)

    // Search
    @GET("api/search") suspend fun search(@Query("q") q: String, @Query("mode") mode: String): SearchResponse

    // Evaluation
    @Multipart
    @POST("api/eval/ocr/compare")
    suspend fun compareOcr(
        @Part file: MultipartBody.Part,
        @Part("groundTruth") groundTruth: RequestBody,
        @Part("writingStyle") writingStyle: RequestBody,
        @Part("language") language: RequestBody,
        @Part("providers") providers: RequestBody,
    ): OcrCompareResponse

    @GET("api/eval/ocr/stats") suspend fun ocrStats(): OcrStatsResponse
    @POST("api/eval/summary/{id}") suspend fun evaluateSummary(@Path("id") noteId: String, @Body body: EmptyBody = EmptyBody()): SummaryEval
    @GET("api/eval/summary/stats") suspend fun summaryStats(): SummaryStatsResponse
    @GET("api/eval/quiz/stats") suspend fun quizStats(): QuizStatsResponse
}
