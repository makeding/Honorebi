package com.beeregg2001.komorebi.ui.video.smb

import com.beeregg2001.komorebi.setup.SmbConnectionTestResult
import com.beeregg2001.komorebi.ui.video.smb.player.SmbContextBuilder
import jcifs.smb.SmbAuthException
import jcifs.smb.SmbException
import jcifs.smb.SmbFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.FileNotFoundException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

object SmbConnectionTester {
    private const val TEST_TIMEOUT_MS = 10_000L

    internal fun buildTestUrl(ip: String, port: String): Pair<String, String> {
        val trimmedIp = ip.trim()
        val normalizedPort = port.trim().ifEmpty { "445" }
        val parts = trimmedIp.split("/", limit = 2)
        val host = parts[0]
        val share = if (parts.size > 1) parts[1].trim('/') else ""
        val sharePath = if (share.isNotEmpty()) "$share/" else ""
        return "smb://$host:$normalizedPort/$sharePath" to share
    }

    suspend fun test(
        ip: String,
        port: String,
        user: String,
        password: String,
    ): SmbConnectionTestResult = withContext(Dispatchers.IO) {
        val (url, share) = buildTestUrl(ip, port)
        try {
            withTimeout(TEST_TIMEOUT_MS) {
                val context = SmbContextBuilder.build(user.trim(), password)
                try {
                    SmbFile(url, context).use { target ->
                        if (!target.exists()) throw FileNotFoundException()
                        val count = target.listFiles().orEmpty().count { item ->
                            item.use { !it.name.startsWith('.') }
                        }
                        val message = if (share.isEmpty()) {
                            if (count > 0) "接続に成功しました（共有フォルダ ${count} 件を確認）"
                            else "接続に成功しました"
                        } else {
                            "接続に成功しました（フォルダ内の項目 ${count} 件を確認）"
                        }
                        SmbConnectionTestResult(ok = true, itemCount = count, message = message)
                    }
                } finally {
                    context.close()
                }
            }
        } catch (_: TimeoutCancellationException) {
            SmbConnectionTestResult(
                ok = false,
                code = "SMB_TIMEOUT",
                message = "接続がタイムアウトしました。アドレス・ポート番号・ファイアウォールを確認してください。",
            )
        } catch (error: CancellationException) {
            throw error
        } catch (_: SmbAuthException) {
            SmbConnectionTestResult(
                ok = false,
                code = "SMB_AUTH",
                message = "認証に失敗しました。ユーザー名とパスワードを確認してください。",
            )
        } catch (_: FileNotFoundException) {
            SmbConnectionTestResult(
                ok = false,
                code = "SMB_NOT_FOUND",
                message = "指定された共有フォルダが見つかりません。アドレスと共有フォルダ名を確認してください。",
            )
        } catch (error: SmbException) {
            when (error.cause) {
                is UnknownHostException -> SmbConnectionTestResult(
                    ok = false,
                    code = "SMB_UNKNOWN_HOST",
                    message = "ホスト名を解決できませんでした。IP アドレスまたはホスト名を確認してください。",
                )
                is SocketTimeoutException -> SmbConnectionTestResult(
                    ok = false,
                    code = "SMB_TIMEOUT",
                    message = "接続がタイムアウトしました。アドレス・ポート番号・ファイアウォールを確認してください。",
                )
                else -> SmbConnectionTestResult(
                    ok = false,
                    code = "SMB_${error.ntStatus.toUInt().toString(16).uppercase()}",
                    message = "共有フォルダにアクセスできません。アドレス・アクセス権を確認してください。",
                )
            }
        } catch (_: UnknownHostException) {
            SmbConnectionTestResult(
                ok = false,
                code = "SMB_UNKNOWN_HOST",
                message = "ホスト名を解決できませんでした。IP アドレスまたはホスト名を確認してください。",
            )
        } catch (_: SocketTimeoutException) {
            SmbConnectionTestResult(
                ok = false,
                code = "SMB_TIMEOUT",
                message = "接続がタイムアウトしました。アドレス・ポート番号・ファイアウォールを確認してください。",
            )
        } catch (_: IOException) {
            SmbConnectionTestResult(
                ok = false,
                code = "SMB_NETWORK",
                message = "SMB サーバーに接続できませんでした。ネットワークとアドレスを確認してください。",
            )
        } catch (_: Exception) {
            SmbConnectionTestResult(
                ok = false,
                code = "SMB_TEST_FAILED",
                message = "SMB 接続テストに失敗しました。入力内容を確認してください。",
            )
        }
    }
}
