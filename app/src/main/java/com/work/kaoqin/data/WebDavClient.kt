package com.work.kaoqin.data

import android.util.Base64
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

data class WebDavConfig(
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val directory: String = "KaoQinBackup"
) {
    /** 规范化服务器地址：缺少协议时默认 https，并确保以 / 结尾。 */
    fun normalizedServerUrl(): String {
        var u = serverUrl.trim()
        if (u.isEmpty()) return ""
        if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) {
            u = "https://$u"
        }
        return u.trimEnd('/') + "/"
    }

    fun directorySegments(): List<String> =
        directory.trim().replace('\\', '/').split('/').map { it.trim() }.filter { it.isNotEmpty() }

    fun validate(): String? {
        val u = normalizedServerUrl()
        if (u.isEmpty()) return "请填写服务器地址"
        val parsed = try {
            URL(u)
        } catch (_: Exception) {
            return "服务器地址格式不正确"
        }
        if (parsed.protocol != "http" && parsed.protocol != "https") {
            return "服务器地址需以 http:// 或 https:// 开头"
        }
        if (parsed.host.isNullOrBlank()) return "服务器地址格式不正确"
        val segs = directorySegments()
        if (segs.any { it == "." || it == ".." }) return "保存目录不能包含 . 或 .."
        return null
    }
}

data class WebDavFile(
    val name: String,
    val size: Long,
    val modified: String
)

class WebDavException(message: String) : Exception(message)

object WebDavClient {

    private const val MAX_RESPONSE_BYTES = 60_000_000
    private const val PROPFIND_BODY =
        "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
            "<d:propfind xmlns:d=\"DAV:\"><d:prop>" +
            "<d:resourcetype/><d:getcontentlength/><d:getlastmodified/>" +
            "</d:prop></d:propfind>"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    private data class HttpResponse(val code: Int, val body: String)

    private data class RawEntry(
        val name: String,
        val size: Long,
        val modified: String,
        val isCollection: Boolean
    )

    /** 测试服务器地址和账号密码是否可用，失败抛出 WebDavException。 */
    fun testConnection(cfg: WebDavConfig) {
        val r = request(
            cfg = cfg,
            method = "PROPFIND",
            url = cfg.normalizedServerUrl(),
            body = PROPFIND_BODY.toByteArray(Charsets.UTF_8),
            contentType = "application/xml; charset=utf-8",
            depth = "0"
        )
        if (r.code != 207 && r.code != 200) throw httpError(r.code)
    }

    /** 上传备份文件；自动创建远程目录。 */
    fun upload(cfg: WebDavConfig, fileName: String, bytes: ByteArray) {
        // 先做一次轻量探测，账号或密码错误时能直接给出准确提示
        testConnection(cfg)
        val dirUrl = ensureDirectory(cfg)
        val target = dirUrl + encodeSegment(fileName)
        val r = request(
            cfg = cfg,
            method = "PUT",
            url = target,
            body = bytes,
            contentType = "application/json; charset=utf-8"
        )
        if (r.code !in 200..299) throw httpError(r.code)
    }

    /** 列出远程目录里的备份文件，按文件名倒序（最新的在最前）。 */
    fun listBackups(cfg: WebDavConfig): List<WebDavFile> {
        val dirUrl = buildDirUrl(cfg)
        val r = request(
            cfg = cfg,
            method = "PROPFIND",
            url = dirUrl,
            body = PROPFIND_BODY.toByteArray(Charsets.UTF_8),
            contentType = "application/xml; charset=utf-8",
            depth = "1"
        )
        if (r.code == 404 || r.code == 409) return emptyList()
        if (r.code != 207 && r.code != 200) throw httpError(r.code)
        val parsed = try {
            parseMultiStatus(r.body)
        } catch (_: Exception) {
            throw WebDavException("无法解析网盘返回的备份列表")
        }
        return parsed
            .filter {
                !it.isCollection &&
                    it.name.startsWith("kaoqin-backup-", ignoreCase = true) &&
                    it.name.endsWith(".json", ignoreCase = true)
            }
            .map { WebDavFile(it.name, it.size, it.modified) }
            .sortedByDescending { it.name }
    }

    /** 下载指定备份文件内容。 */
    fun download(cfg: WebDavConfig, fileName: String): String {
        val target = buildDirUrl(cfg) + encodeSegment(fileName)
        val r = request(cfg = cfg, method = "GET", url = target)
        if (r.code !in 200..299) throw httpError(r.code)
        if (r.body.isEmpty()) throw WebDavException("备份文件是空的")
        return r.body
    }

    private fun ensureDirectory(cfg: WebDavConfig): String {
        var cur = cfg.normalizedServerUrl()
        for (seg in cfg.directorySegments()) {
            cur += encodeSegment(seg) + "/"
            val r = request(cfg = cfg, method = "MKCOL", url = cur)
            when (r.code) {
                200, 201, 204, 405 -> Unit
                else -> throw httpError(r.code)
            }
        }
        return cur
    }

    private fun buildDirUrl(cfg: WebDavConfig): String {
        val base = cfg.normalizedServerUrl()
        val segs = cfg.directorySegments()
        if (segs.isEmpty()) return base
        return base + segs.joinToString("") { encodeSegment(it) + "/" }
    }

    private fun encodeSegment(s: String): String =
        URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun authorization(cfg: WebDavConfig): String? {
        if (cfg.username.isEmpty() && cfg.password.isEmpty()) return null
        val raw = "${cfg.username}:${cfg.password}".toByteArray(Charsets.UTF_8)
        return "Basic " + Base64.encodeToString(raw, Base64.NO_WRAP)
    }

    private fun request(
        cfg: WebDavConfig,
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null,
        contentType: String? = null,
        depth: String? = null
    ): HttpResponse {
        var currentUrl = url
        var sendAuth = true
        val auth = authorization(cfg)
        for (hop in 0..5) {
            val httpUrl = try {
                currentUrl.toHttpUrl()
            } catch (_: Exception) {
                throw WebDavException("服务器地址格式不正确")
            }
            val requestBody = body?.toRequestBody(contentType?.toMediaTypeOrNull())
            val builder = Request.Builder()
                .url(httpUrl)
                .method(method, requestBody)
            if (depth != null) builder.header("Depth", depth)
            if (sendAuth && auth != null) builder.header("Authorization", auth)
            for ((k, v) in headers) builder.header(k, v)
            builder.header("User-Agent", "KaoQin/1.3 Android")

            val response = try {
                client.newCall(builder.build()).execute()
            } catch (e: Exception) {
                throw connectionError(e)
            }

            var nextUrl: String? = null
            var code = 0
            var text = ""
            try {
                response.use { resp ->
                    code = resp.code
                    val loc = resp.header("Location")
                    if ((code == 301 || code == 302 || code == 303 || code == 307 || code == 308) &&
                        !loc.isNullOrBlank() && hop < 5
                    ) {
                        val next = httpUrl.resolve(loc)
                        if (next != null) {
                            if (!next.host.equals(httpUrl.host, ignoreCase = true)) sendAuth = false
                            nextUrl = next.toString()
                        }
                    } else {
                        text = readResponse(resp)
                    }
                }
            } catch (e: WebDavException) {
                throw e
            } catch (e: Exception) {
                throw WebDavException("读取服务器响应失败：${e.message ?: e.javaClass.simpleName}")
            }

            val redirectUrl = nextUrl
            if (redirectUrl != null) {
                currentUrl = redirectUrl
                continue
            }
            return HttpResponse(code, text)
        }
        throw WebDavException("重定向次数过多")
    }

    private fun connectionError(e: Exception): WebDavException = when (e) {
        is SSLException -> WebDavException("HTTPS 证书校验失败，请检查服务器地址和证书")
        is UnknownHostException -> WebDavException("无法解析服务器地址，请检查地址和网络")
        is SocketTimeoutException -> WebDavException("连接超时，请检查网络或服务器地址")
        is ConnectException -> WebDavException("无法连接服务器，请检查地址、端口和网络")
        else -> WebDavException("无法连接服务器：${e.message ?: e.javaClass.simpleName}")
    }

    private fun readResponse(resp: Response): String {
        val respBody = resp.body ?: return ""
        if (respBody.contentLength() > MAX_RESPONSE_BYTES) {
            throw WebDavException("服务器返回内容过大")
        }
        val stream = respBody.byteStream()
        return stream.use { input ->
            val bos = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > MAX_RESPONSE_BYTES) throw WebDavException("服务器返回内容过大")
                bos.write(buf, 0, n)
            }
            bos.toString("UTF-8")
        }
    }

    private fun httpError(code: Int): WebDavException = WebDavException(
        when (code) {
            401 -> "账号或密码错误（401）"
            403 -> "没有权限（403），请检查账号权限和目录"
            404 -> "地址或目录不存在（404），请检查服务器地址"
            405 -> "服务器不支持此操作（405），请确认填写的是 WebDAV 地址"
            409 -> "目录不存在或无法创建（409），请检查服务器地址"
            423 -> "资源被锁定（423），请稍后再试"
            507 -> "网盘空间不足（507）"
            else -> "服务器返回 HTTP $code"
        }
    )

    private fun parseMultiStatus(xml: String): List<RawEntry> {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = false
        val parser = factory.newPullParser()
        parser.setInput(StringReader(xml))

        val out = ArrayList<RawEntry>()
        var inResponse = false
        var href = ""
        var modified = ""
        var size = 0L
        var isCollection = false
        var currentTag = ""
        val text = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = localName(parser.name)
                    if (tag == "response") {
                        inResponse = true
                        href = ""
                        modified = ""
                        size = 0L
                        isCollection = false
                        currentTag = ""
                    } else if (inResponse && (tag == "href" || tag == "getlastmodified" || tag == "getcontentlength" || tag == "collection")) {
                        if (tag == "collection") isCollection = true
                        currentTag = tag
                        text.setLength(0)
                    }
                }
                XmlPullParser.TEXT -> {
                    if (currentTag.isNotEmpty()) text.append(parser.text)
                }
                XmlPullParser.END_TAG -> {
                    val tag = localName(parser.name)
                    if (inResponse && tag == currentTag) {
                        when (tag) {
                            "href" -> href = text.toString().trim()
                            "getlastmodified" -> modified = text.toString().trim()
                            "getcontentlength" -> size = text.toString().trim().toLongOrNull() ?: 0L
                        }
                        currentTag = ""
                    }
                    if (tag == "response") {
                        if (href.isNotEmpty()) {
                            val raw = href.trimEnd('/').substringAfterLast('/')
                            val name = try {
                                URLDecoder.decode(raw, "UTF-8")
                            } catch (_: Exception) {
                                raw
                            }
                            if (name.isNotEmpty()) out.add(RawEntry(name, size, modified, isCollection))
                        }
                        inResponse = false
                        currentTag = ""
                    }
                }
            }
            event = parser.next()
        }
        return out
    }

    private fun localName(raw: String?): String =
        (raw ?: "").substringAfter(':').lowercase(Locale.US)
}