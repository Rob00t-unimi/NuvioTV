package com.nuvio.tv.core.server

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import fi.iki.elonen.NanoHTTPD
import java.util.UUID

/**
 * Ephemeral LAN HTTP server hosted on the TV during QR login when the configured Supabase backend
 * does not expose the remote TV QR RPC/Edge Function flow.
 *
 * The user scans the QR code on their phone (same Wi-Fi), enters email/password with mobile
 * autofill, and the TV signs in directly against its configured Supabase Auth endpoint.
 */
class LocalTvLoginServer(
    private val onAuthenticate: (email: String, password: String, isSignUp: Boolean) -> Result<Unit>,
    port: Int = 0
) : NanoHTTPD(port) {

    val sessionToken: String = UUID.randomUUID().toString().replace("-", "").take(16)
    private val gson = Gson()
    private val mapType = object : TypeToken<Map<String, Any?>>() {}.type

    override fun serve(session: IHTTPSession): Response {
        return when {
            session.method == Method.GET && (session.uri == "/login" || session.uri == "/") -> {
                val token = session.parameters["t"]?.firstOrNull().orEmpty()
                if (token != sessionToken) {
                    newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Sessione QR scaduta o non valida.")
                } else {
                    newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", buildHtml(sessionToken))
                }
            }
            session.method == Method.POST && session.uri == "/api/login" -> handleLoginPost(session)
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
        }
    }

    private fun handleLoginPost(session: IHTTPSession): Response {
        val bodyMap = HashMap<String, String>()
        return try {
            session.parseBody(bodyMap)
            val raw = bodyMap["postData"].orEmpty()
            val payload: Map<String, Any?> = gson.fromJson(raw, mapType) ?: emptyMap()
            val token = (payload["token"] as? String).orEmpty()
            if (token != sessionToken) {
                return jsonResponse(Response.Status.FORBIDDEN, mapOf("ok" to false, "error" to "Sessione QR scaduta. Riscansiona il QR dalla TV."))
            }
            val email = (payload["email"] as? String).orEmpty().trim()
            val password = (payload["password"] as? String).orEmpty()
            val mode = (payload["mode"] as? String).orEmpty()
            if (email.isBlank() || password.isBlank()) {
                return jsonResponse(Response.Status.BAD_REQUEST, mapOf("ok" to false, "error" to "Inserisci email e password."))
            }
            val result = onAuthenticate(email, password, mode.equals("signup", ignoreCase = true))
            result.fold(
                onSuccess = { jsonResponse(Response.Status.OK, mapOf("ok" to true)) },
                onFailure = { err ->
                    jsonResponse(
                        Response.Status.UNAUTHORIZED,
                        mapOf("ok" to false, "error" to (err.message ?: "Credenziali non valide."))
                    )
                }
            )
        } catch (t: Throwable) {
            jsonResponse(
                Response.Status.INTERNAL_ERROR,
                mapOf("ok" to false, "error" to (t.message ?: "Errore interno."))
            )
        }
    }

    private fun jsonResponse(status: Response.Status, body: Map<String, Any?>): Response =
        newFixedLengthResponse(status, "application/json; charset=utf-8", gson.toJson(body))

    private fun buildHtml(token: String): String = """
        <!DOCTYPE html>
        <html lang="it">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width, initial-scale=1" />
          <title>Nuvio Custom — Accesso TV</title>
          <style>
            * { box-sizing: border-box; }
            body {
              margin: 0; min-height: 100vh; display: flex; align-items: center; justify-content: center;
              background: radial-gradient(circle at top left, #241446 0%, #09090d 65%);
              color: #f5f7f8; font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif;
              padding: 20px;
            }
            .card {
              width: 100%; max-width: 400px; background: rgba(255,255,255,0.05);
              border: 1px solid rgba(255,255,255,0.12); border-radius: 20px; padding: 28px 24px;
              backdrop-filter: blur(12px);
            }
            h1 { margin: 0 0 6px; font-size: 24px; font-weight: 700; }
            p.sub { margin: 0 0 22px; color: #9ea4ad; font-size: 14px; line-height: 1.45; }
            label { display: block; font-size: 13px; color: #c7ccd4; margin-bottom: 6px; }
            input {
              width: 100%; padding: 13px 14px; margin-bottom: 14px; border-radius: 12px;
              border: 1px solid rgba(255,255,255,0.16); background: rgba(0,0,0,0.45);
              color: #fff; font-size: 16px; outline: none;
            }
            input:focus { border-color: #7c6bff; }
            button.primary {
              width: 100%; padding: 14px; border: 0; border-radius: 14px;
              background: #fff; color: #09090d; font-size: 16px; font-weight: 600;
              cursor: pointer; margin-top: 4px;
            }
            button.primary:disabled { opacity: 0.55; cursor: default; }
            .msg { margin-top: 14px; padding: 12px; border-radius: 12px; font-size: 14px; display: none; }
            .msg.err { display: block; background: rgba(198,40,40,0.25); color: #ff8a8a; border: 1px solid rgba(255,110,110,0.3); }
            .msg.ok { display: block; background: rgba(46,125,50,0.25); color: #8dff9f; border: 1px solid rgba(124,255,155,0.3); }
          </style>
        </head>
        <body>
          <div class="card">
            <h1>Nuvio Custom TV</h1>
            <p class="sub">Inserisci le credenziali del tuo account per accedere subito sulla TV.</p>
            <form id="loginForm">
              <label for="email">Email</label>
              <input id="email" type="email" autocomplete="email" required placeholder="nome@esempio.com" />
              <label for="password">Password</label>
              <input id="password" type="password" autocomplete="current-password" required placeholder="••••••••" />
              <button id="submitBtn" class="primary" type="submit">Accedi alla TV</button>
            </form>
            <div id="statusMsg" class="msg"></div>
          </div>
          <script>
            const form = document.getElementById('loginForm');
            const btn = document.getElementById('submitBtn');
            const msg = document.getElementById('statusMsg');
            form.addEventListener('submit', async (e) => {
              e.preventDefault();
              msg.className = 'msg';
              msg.textContent = '';
              btn.disabled = true;
              btn.textContent = 'Accesso in corso...';
              try {
                const res = await fetch('/api/login', {
                  method: 'POST',
                  headers: { 'Content-Type': 'application/json' },
                  body: JSON.stringify({
                    token: '$token',
                    email: document.getElementById('email').value.trim(),
                    password: document.getElementById('password').value,
                    mode: 'signin'
                  })
                });
                const data = await res.json();
                if (data.ok) {
                  msg.className = 'msg ok';
                  msg.textContent = 'Accesso completato! Puoi tornare alla TV.';
                  btn.textContent = 'Connesso';
                } else {
                  msg.className = 'msg err';
                  msg.textContent = data.error || 'Accesso fallito.';
                  btn.disabled = false;
                  btn.textContent = 'Accedi alla TV';
                }
              } catch (err) {
                msg.className = 'msg err';
                msg.textContent = 'Connessione alla TV persa. Riprova.';
                btn.disabled = false;
                btn.textContent = 'Accedi alla TV';
              }
            });
          </script>
        </body>
        </html>
    """.trimIndent()
}
