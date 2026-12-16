package com.community.gov.core.network

import com.community.gov.core.session.SessionEvents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * 后端契约客户端：统一响应体 {code,message,data,request_id}，
 * Bearer 鉴权 + refresh 单飞轮换（旧 refresh 会吊销该用户全部令牌，必须串行）。
 *
 * 业务模块用 getJson / postJson / patchJson / pageJson 四个通用方法，不再逐个写请求。
 */
class ApiClient(private val tokens: TokenStore) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        // 后端对可选字段会返回 null（如 payer_phone），非空 DTO 字段按默认值兜底，避免整条响应解析失败。
        coerceInputValues = true
    }

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    /** 无鉴权拦截器：刷新令牌与免鉴权下载使用，避免 401 -> 刷新 -> 401 递归。 */
    private val bare = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(120, TimeUnit.SECONDS)
        .build()

    private val client: OkHttpClient = bare.newBuilder().addInterceptor(AuthInterceptor()).build()

    private val refreshLock = Any()

    /** 一次已完成（或失败）的 HTTP 交换；entry 指向 [NetworkLog] 里的记录。 */
    private data class Resp(val status: Int, val text: String, val entry: Long)

    // ---------- 通用请求 ----------

    suspend fun <T> getJson(
        path: String,
        query: Map<String, String?> = emptyMap(),
        serializer: KSerializer<T>,
    ): ApiResult<T> = decodeTyped(exec(get(withQuery(path, query))), serializer)

    suspend fun <T> postJson(
        path: String,
        body: String = "{}",
        serializer: KSerializer<T>,
        idempotent: Boolean = true,
    ): ApiResult<T> = decodeTyped(exec(post(path, body, idempotent)), serializer)

    suspend fun <T> patchJson(
        path: String,
        body: String = "{}",
        serializer: KSerializer<T>,
        idempotent: Boolean = true,
    ): ApiResult<T> = decodeTyped(exec(patch(path, body, idempotent)), serializer)

    suspend fun <T> putJson(
        path: String,
        body: String = "{}",
        serializer: KSerializer<T>,
        idempotent: Boolean = false,
    ): ApiResult<T> = decodeTyped(exec(put(path, body, idempotent)), serializer)

    suspend fun patchUnit(
        path: String,
        body: String = "{}",
        idempotent: Boolean = false,
    ): ApiResult<Unit> = decodeUnit(exec(patch(path, body, idempotent)))

    suspend fun putUnit(
        path: String,
        body: String = "{}",
        idempotent: Boolean = false,
    ): ApiResult<Unit> = decodeUnit(exec(put(path, body, idempotent)))

    suspend fun deleteUnit(path: String): ApiResult<Unit> = decodeUnit(exec(delete(path)))

    /** 分页响应：{items,total,page,size}。 */
    suspend fun <T> pageJson(
        path: String,
        query: Map<String, String?> = emptyMap(),
        itemSerializer: KSerializer<T>,
    ): ApiResult<PageDto<T>> = decodeTyped(exec(get(withQuery(path, query))), PageDto.serializer(itemSerializer))

    suspend fun postUnit(
        path: String,
        body: String = "{}",
        idempotent: Boolean = true,
    ): ApiResult<Unit> = decodeUnit(exec(post(path, body, idempotent)))

    val encoder: Json get() = json

    // ---------- M0 接口 ----------

    suspend fun login(username: String, password: String): ApiResult<LoginData> = decodeTyped(
        exec(post("api/v1/auth/login", json.encodeToString(LoginRequest.serializer(), LoginRequest(username, password)), idempotent = false)),
        LoginData.serializer(),
    )

    suspend fun me(): ApiResult<UserDto> = decodeTyped(exec(get("api/v1/auth/me")), UserDto.serializer())

    suspend fun logout(refreshToken: String): ApiResult<Unit> = decodeUnit(
        exec(post("api/v1/auth/logout", json.encodeToString(LogoutRequest.serializer(), LogoutRequest(refreshToken)), idempotent = false)),
    )

    suspend fun changePassword(oldPassword: String, newPassword: String): ApiResult<Unit> = decodeUnit(
        exec(
            post(
                "api/v1/auth/password/change",
                json.encodeToString(PasswordChangeRequest.serializer(), PasswordChangeRequest(oldPassword, newPassword)),
                idempotent = false,
            ),
        ),
    )

    suspend fun dicts(): ApiResult<DictsDto> = decodeTyped(exec(get("api/v1/dicts")), DictsDto.serializer())

    /** 探活；「连接不可用」横幅的重试按钮走这里。 */
    suspend fun healthz(): ApiResult<HealthDto> = decodeTyped(exec(get("healthz")), HealthDto.serializer())

    suspend fun uploadFile(
        bytes: ByteArray,
        fileName: String,
        mimeType: String,
        bizType: String? = null,
        bizId: String? = null,
    ): ApiResult<FileDto> {
        val builder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", fileName, bytes.toRequestBody(mimeType.toMediaType()))
        if (!bizType.isNullOrBlank()) builder.addFormDataPart("biz_type", bizType)
        if (!bizId.isNullOrBlank()) builder.addFormDataPart("biz_id", bizId)
        val request = Request.Builder()
            .url(absoluteUrl("api/v1/admin/files"))
            .post(builder.build())
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .build()
        return decodeTyped(exec(request), FileDto.serializer())
    }

    suspend fun fileUrl(fileId: String): ApiResult<FileUrlDto> =
        decodeTyped(exec(post("api/v1/admin/files/" + fileId + "/url", "{}", idempotent = false)), FileUrlDto.serializer())

    suspend fun download(pathOrUrl: String): ApiResult<ByteArray> = withContext(Dispatchers.IO) {
        try {
            bare.newCall(Request.Builder().url(absoluteUrl(pathOrUrl)).get().build()).execute().use { response ->
                if (!response.isSuccessful) {
                    ApiResult.Err(response.code, "文件下载失败（HTTP " + response.code + "）")
                } else {
                    ApiResult.Ok(response.body?.bytes() ?: ByteArray(0))
                }
            }
        } catch (e: IOException) {
            ApiResult.Net(e.message ?: "网络异常")
        }
    }

    fun absoluteUrl(path: String): String {
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        val base = tokens.baseUrl.trimEnd('/')
        return if (path.startsWith("/")) base + path else base + "/" + path
    }

    // ---------- 请求构建 ----------

    private fun withQuery(path: String, query: Map<String, String?>): String {
        if (query.isEmpty()) return path
        val encoded = query.entries
            .filter { it.value != null }
            .joinToString("&") { (key, value) -> encode(key) + "=" + encode(value!!) }
        if (encoded.isEmpty()) return path
        return path + (if (path.contains("?")) "&" else "?") + encoded
    }

    private fun encode(raw: String): String = URLEncoder.encode(raw, "UTF-8")

    /**
     * 地址非法时宁可回退到默认地址并走网络失败分支（可读文案），也不让 IllegalArgumentException 崩到主线程。
     * 保存侧已用 TokenStore.isUsable 拦截，这里是兜底。
     */
    private fun requestBuilder(path: String): Request.Builder {
        val url = absoluteUrl(path)
        return runCatching { Request.Builder().url(url) }.getOrElse {
            Request.Builder().url(TokenStore.DEFAULT_BASE_URL.trimEnd('/') + "/" + path.trimStart('/'))
        }
    }

    private fun get(path: String): Request = requestBuilder(path).get().build()

    private fun post(path: String, body: String, idempotent: Boolean = true): Request {
        val builder = requestBuilder(path).post(body.toRequestBody(jsonMedia))
        if (idempotent) builder.header("Idempotency-Key", UUID.randomUUID().toString())
        return builder.build()
    }

    private fun patch(path: String, body: String, idempotent: Boolean = true): Request {
        val builder = requestBuilder(path).patch(body.toRequestBody(jsonMedia))
        if (idempotent) builder.header("Idempotency-Key", UUID.randomUUID().toString())
        return builder.build()
    }

    private fun put(path: String, body: String, idempotent: Boolean = false): Request {
        val builder = requestBuilder(path).put(body.toRequestBody(jsonMedia))
        if (idempotent) builder.header("Idempotency-Key", UUID.randomUUID().toString())
        return builder.build()
    }

    private fun delete(path: String): Request = requestBuilder(path).delete().build()

    /** 传输层瞬时失败与网关 5xx 才重试；4xx 是业务判定，重试无意义。 */
    private val retryStatuses = setOf(502, 503, 504)

    /**
     * 只有幂等请求才允许自动重试：GET，或带 Idempotency-Key 的写请求。
     * 重试复用同一个 Request（同一个幂等键），后端命中缓存即为同一次操作。
     */
    private fun canRetry(request: Request): Boolean =
        request.method == "GET" || request.header("Idempotency-Key") != null

    private fun logPath(request: Request): String {
        val query = request.url.query
        return request.url.encodedPath + (if (query.isNullOrBlank()) "" else "?" + query)
    }

    /** 300ms、600ms 递增退避，不抖动，便于测试复现。 */
    private fun backoffMs(attempt: Int): Long = 300L * attempt

    private fun describeRetries(retries: Int, lastError: String): String =
        if (retries > 0) "重试 " + retries + " 次仍失败：" + lastError else lastError

    private suspend fun exec(request: Request): Resp? = withContext(Dispatchers.IO) {
        val maxAttempts = if (canRetry(request)) 3 else 1
        val entry = NetworkLog.begin(request.method, logPath(request))
        val started = System.currentTimeMillis()
        var attempt = 0
        var retries = 0
        var lastError = ""
        while (attempt < maxAttempts) {
            attempt += 1
            var failure: String? = null
            var resp: Resp? = null
            try {
                resp = client.newCall(request).execute().use { response ->
                    Resp(response.code, response.body?.string().orEmpty(), entry)
                }
                failure = null
            } catch (e: IOException) {
                resp = null
                failure = e.message ?: "网络异常"
            }
            if (resp == null) {
                lastError = failure ?: "网络异常"
                if (attempt < maxAttempts) {
                    retries += 1
                    delay(backoffMs(attempt))
                    continue
                }
                NetworkLog.fail(entry, System.currentTimeMillis() - started, describeRetries(retries, lastError))
                NetStatus.onTransportFail(lastError)
                return@withContext null
            }
            if (resp.status in retryStatuses && attempt < maxAttempts) {
                lastError = "HTTP " + resp.status
                retries += 1
                delay(backoffMs(attempt))
                continue
            }
            NetworkLog.finish(entry, resp.status, System.currentTimeMillis() - started)
            if (retries > 0) NetworkLog.detail(entry, null, null, "重试 " + retries + " 次后成功")
            NetStatus.onTransportOk()
            return@withContext resp
        }
        null
    }

    // ---------- 响应解析 ----------

    private fun envelope(text: String): ApiEnvelope<JsonElement>? =
        runCatching { json.decodeFromString(ApiEnvelope.serializer(JsonElement.serializer()), text) }.getOrNull()

    private fun <T> decodeTyped(resp: Resp?, serializer: KSerializer<T>): ApiResult<T> {
        if (resp == null) return ApiResult.Net("网络请求失败，请检查服务器地址与网络")
        val env = envelope(resp.text)
            ?: return ApiResult.Err(
                if (resp.status in 200..299) 0 else resp.status,
                if (resp.status in 200..299) "服务响应格式异常" else "服务返回 HTTP " + resp.status,
            ).also { NetworkLog.detail(resp.entry, null, null, "响应体不是统一信封") }
        NetworkLog.detail(resp.entry, env.code, env.requestId)
        if (env.code != 0) {
            logValidation(resp.entry, env)
            return errorResult(env)
        }
        val data = env.data ?: return ApiResult.Err(resp.status, "响应缺少 data")
        return runCatching { ApiResult.Ok(json.decodeFromJsonElement(serializer, data)) }
            .getOrElse { error ->
                ApiResult.Err(resp.status, "服务返回的数据格式与约定不一致，请稍后重试或联系管理员").also {
                    NetworkLog.detail(resp.entry, env.code, env.requestId, "解析失败：" + (error.message ?: ""))
                }
            }
    }

    private fun decodeUnit(resp: Resp?): ApiResult<Unit> {
        if (resp == null) return ApiResult.Net("网络请求失败，请检查服务器地址与网络")
        if (resp.text.isBlank() && resp.status in 200..299) return ApiResult.Ok(Unit)
        val env = envelope(resp.text)
            ?: return ApiResult.Err(
                if (resp.status in 200..299) 0 else resp.status,
                if (resp.status in 200..299) "服务响应格式异常" else "服务返回 HTTP " + resp.status,
            )
        NetworkLog.detail(resp.entry, env.code, env.requestId)
        if (env.code != 0) {
            logValidation(resp.entry, env)
            return errorResult(env)
        }
        return ApiResult.Ok(Unit)
    }

    private fun errorResult(env: ApiEnvelope<JsonElement>): ApiResult<Nothing> {
        // 40101/40102 是身份问题：清令牌并广播全局失效，由导航层跳回登录页（40301 是权限问题，不清令牌）。
        if (env.code == 40101 || env.code == 40102) {
            tokens.clearTokens()
            SessionEvents.onUnauthorized(env.message)
        }
        val retry = env.data?.let { data ->
            runCatching { json.decodeFromJsonElement(RetryAfterData.serializer(), data).retryAfter }.getOrNull()
        }?.takeIf { it > 0 }
        // 42201 的 data 是字段级校验明细：界面给中文短句，字段路径与英文原文进网络日志（DEF-03）。
        val message = when (env.code) {
            42201 -> ValidationText.summarize(env.data)?.let { "提交内容未通过校验：" + it } ?: env.message
            else -> env.message
        }
        return ApiResult.Err(env.code, message.ifBlank { "请求失败（" + env.code + "）" }, retry)
    }

    private fun logValidation(id: Long, env: ApiEnvelope<JsonElement>) {
        val data = env.data ?: return
        if (env.code == 42201) NetworkLog.detail(id, env.code, env.requestId, "校验原文：" + data.toString())
    }

    // ---------- 令牌刷新 ----------

    /**
     * 刷新结果三态（2026-12-08 审查 C7）：以前网络异常也返回 null，被拦截器当成「令牌失效」，
     * 于是 errorResult 见到 40101 就清令牌——弱网抖一次就把仍有效的 refresh 丢掉、强制回登录页。
     * 现在只有服务端明确拒绝才算 Invalid，网络异常/5xx 记为 Offline 并按网络错误抛出。
     */
    private sealed interface RefreshOutcome {
        data class Fresh(val access: String) : RefreshOutcome
        object Invalid : RefreshOutcome
        object Offline : RefreshOutcome
    }

    /** 单飞刷新：并发 401 只用一个 refresh 换新令牌，其余线程复用结果。 */
    private fun refreshBlocking(staleAccess: String?): RefreshOutcome = synchronized(refreshLock) {
        val current = tokens.access
        if (!current.isNullOrBlank() && current != staleAccess) return RefreshOutcome.Fresh(current)
        val refreshToken = tokens.refresh ?: return RefreshOutcome.Invalid
        val request = Request.Builder()
            .url(absoluteUrl("api/v1/auth/refresh"))
            .post(json.encodeToString(RefreshRequest.serializer(), RefreshRequest(refreshToken)).toRequestBody(jsonMedia))
            .build()
        val response = try {
            bare.newCall(request).execute()
        } catch (e: IOException) {
            return RefreshOutcome.Offline
        }
        response.use {
            val httpCode = it.code
            val env = envelope(it.body?.string().orEmpty())
            val data = env?.data
            if (env == null || env.code != 0 || data == null) {
                // 5xx 或响应体残缺：判断不了令牌是否失效，按网络问题处理，绝不清令牌。
                return if (httpCode >= 500 || env == null) RefreshOutcome.Offline else RefreshOutcome.Invalid
            }
            val pair = runCatching { json.decodeFromJsonElement(TokenPair.serializer(), data) }.getOrNull()
                ?: return RefreshOutcome.Offline
            tokens.saveTokens(pair.accessToken, pair.refreshToken)
            return RefreshOutcome.Fresh(pair.accessToken)
        }
    }

    private inner class AuthInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val original = chain.request()
            val token = tokens.access
            val first = if (token.isNullOrBlank()) {
                original
            } else {
                original.newBuilder().header("Authorization", "Bearer " + token).build()
            }
            val response = chain.proceed(first)
            val path = original.url.encodedPath
            val isAuthPath = path.contains("/auth/login") || path.contains("/auth/refresh")
            if (response.code != 401 || isAuthPath) return response
            return when (val outcome = refreshBlocking(token)) {
                is RefreshOutcome.Fresh -> {
                    response.close()
                    chain.proceed(original.newBuilder().header("Authorization", "Bearer " + outcome.access).build())
                }
                // 服务端拒绝：放行原 401，交给 errorResult 按 40101 清令牌并回登录页。
                RefreshOutcome.Invalid -> response
                // 网络问题：抛出网络异常（ApiResult.Net），令牌与登录态都保留。
                RefreshOutcome.Offline -> {
                    response.close()
                    throw IOException("刷新令牌失败：网络不可用")
                }
            }
        }
    }
}
