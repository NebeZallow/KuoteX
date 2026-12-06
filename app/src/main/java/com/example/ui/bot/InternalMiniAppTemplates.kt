package com.example.ui.bot

import com.example.ui.botapi.BotRegistry
import com.example.ui.botapi.BotWebApp
import com.example.ui.botapi.CustomBot
import org.json.JSONArray
import org.json.JSONObject

data class MiniAppTemplatePreset(
    val id: String,
    val title: String,
    val subtitle: String,
    val defaultShortName: String,
    val defaultCta: String,
    val defaultAccentHex: String
)

object InternalMiniAppTemplates {
    val presets: List<MiniAppTemplatePreset> = listOf(
        MiniAppTemplatePreset(
            id = "shop",
            title = "Витрина магазина",
            subtitle = "Каталог товаров, корзина и оформление заказа",
            defaultShortName = "shop",
            defaultCta = "Оформить заказ",
            defaultAccentHex = "#2AABEE"
        ),
        MiniAppTemplatePreset(
            id = "booking",
            title = "Запись на услуги",
            subtitle = "Выбор услуги, даты и времени визита",
            defaultShortName = "booking",
            defaultCta = "Записаться",
            defaultAccentHex = "#24B47E"
        ),
        MiniAppTemplatePreset(
            id = "dashboard",
            title = "Дашборд и аналитика",
            subtitle = "Метрики, баланс и быстрые действия",
            defaultShortName = "stats",
            defaultCta = "Обновить данные",
            defaultAccentHex = "#7C5CFF"
        ),
        MiniAppTemplatePreset(
            id = "quiz",
            title = "Квиз и опрос",
            subtitle = "Интерактивные вопросы с подсчётом баллов",
            defaultShortName = "quiz",
            defaultCta = "Отправить ответы",
            defaultAccentHex = "#F59E0B"
        ),
        MiniAppTemplatePreset(
            id = "form",
            title = "Форма заявки",
            subtitle = "Сбор обращений и обратной связи в чат бота",
            defaultShortName = "feedback",
            defaultCta = "Отправить заявку",
            defaultAccentHex = "#EC4899"
        ),
        MiniAppTemplatePreset(
            id = "custom_html",
            title = "Свой HTML / JS",
            subtitle = "Полный контроль над разметкой, стилями и скриптами",
            defaultShortName = "app",
            defaultCta = "Готово",
            defaultAccentHex = "#2AABEE"
        )
    )

    fun internalUrl(botId: String, shortName: String): String {
        val cleanBot = botId.trim().removePrefix("@")
        val cleanShort = shortName.trim().lowercase().ifBlank { "app" }
        return "internal://$cleanBot/$cleanShort"
    }

    fun isInternalUrl(url: String?): Boolean {
        return url?.startsWith("internal://", ignoreCase = true) == true
    }

    fun resolveWebAppByUrl(botId: String, url: String): BotWebApp? {
        val bot = BotRegistry.getBot(botId) as? CustomBot
        if (bot != null) {
            bot.webApps.firstOrNull { it.url.equals(url, ignoreCase = true) }?.let { return it }
            if (isInternalUrl(url)) {
                val shortName = url.removePrefix("internal://").substringAfter("/", "").substringBefore("?")
                bot.webApps.firstOrNull { it.shortName.equals(shortName, ignoreCase = true) }?.let { return it }
            }
        }
        if (isInternalUrl(url)) {
            val rest = url.removePrefix("internal://")
            val parsedBotId = rest.substringBefore("/").ifBlank { botId }
            val parsedShort = rest.substringAfter("/", "app").substringBefore("?")
            val otherBot = BotRegistry.getBot(parsedBotId) as? CustomBot
            return otherBot?.webApps?.firstOrNull {
                it.shortName.equals(parsedShort, ignoreCase = true) || it.url.equals(url, ignoreCase = true)
            }
        }
        return null
    }

    fun buildTemplateHtml(
        templateId: String,
        title: String,
        subtitle: String,
        accentHex: String,
        ctaText: String,
        itemsRaw: String,
        botUsername: String,
        customHtmlOverride: String = ""
    ): String {
        if (templateId == "custom_html" && customHtmlOverride.isNotBlank()) {
            return customHtmlOverride
        }
        val safeTitle = escapeHtml(title.ifBlank { "Mini App" })
        val safeSubtitle = escapeHtml(subtitle.ifBlank { "Создано в BotFather • @$botUsername" })
        val safeAccent = accentHex.takeIf { it.startsWith("#") && (it.length == 7 || it.length == 9) } ?: "#2AABEE"
        val safeCta = escapeHtml(ctaText.ifBlank { "Отправить" })
        val items = itemsRaw.lines().map { it.trim() }.filter { it.isNotBlank() }

        val bodyContent = when (templateId) {
            "shop" -> {
                val products = items.ifEmpty {
                    listOf("Starter Pack — 290 ★", "Pro Access — 750 ★", "VIP Pass — 1500 ★")
                }
                val cardsJson = JSONArray().apply {
                    products.forEachIndexed { idx, line ->
                        val parts = line.split("—", "-", "|").map { it.trim() }
                        val itemName = parts.firstOrNull().orEmpty().ifBlank { "Товар #${idx + 1}" }
                        val itemPrice = parts.getOrNull(1) ?: "100 ★"
                        put(JSONObject().apply {
                            put("id", idx)
                            put("name", itemName)
                            put("price", itemPrice)
                        })
                    }
                }.toString()
                """
                <div id="catalog"></div>
                <div class="summary-bar">
                  <div>
                    <div class="muted">Выбрано позиций</div>
                    <div id="cartCount" class="big">0</div>
                  </div>
                  <button class="btn-primary" onclick="checkout()">$safeCta</button>
                </div>
                <script>
                  const items = $cardsJson;
                  let counts = {};
                  function syncCartCloud() {
                    try {
                      const tg = window.Telegram && window.Telegram.WebApp;
                      if (tg && tg.CloudStorage) {
                        tg.CloudStorage.setItem('cart', JSON.stringify(counts));
                      }
                      const total = Object.values(counts).reduce((a,b)=>a+b,0);
                      if (tg && tg.MainButton) {
                        if (total > 0) {
                          tg.MainButton.setParams({ text: '$safeCta (' + total + ')', is_visible: true, is_active: true });
                        } else {
                          tg.MainButton.hide();
                        }
                      }
                    } catch (e) {}
                  }
                  function render() {
                    const root = document.getElementById('catalog');
                    root.innerHTML = items.map(it => {
                      const c = counts[it.id] || 0;
                      return '<div class="card row">' +
                        '<div><div class="title">' + escapeHtml(it.name) + '</div><div class="muted">' + escapeHtml(it.price) + '</div></div>' +
                        '<div class="qty">' +
                          '<button class="chip-btn" onclick="upd(' + it.id + ',-1)">−</button>' +
                          '<span>' + c + '</span>' +
                          '<button class="chip-btn accent" onclick="upd(' + it.id + ',1)">+</button>' +
                        '</div></div>';
                    }).join('');
                    const total = Object.values(counts).reduce((a,b)=>a+b,0);
                    document.getElementById('cartCount').innerText = total;
                    syncCartCloud();
                  }
                  function upd(id, delta) {
                    haptic('light');
                    counts[id] = Math.max(0, (counts[id] || 0) + delta);
                    render();
                  }
                  function checkout() {
                    const picked = items.filter(i => (counts[i.id]||0) > 0).map(i => i.name + ' x' + counts[i.id]);
                    if (!picked.length) { hapticNotify('warning'); notify('Добавьте хотя бы один товар'); return; }
                    hapticNotify('success');
                    sendBack('Заказ ($safeTitle): ' + picked.join(', '));
                  }
                  document.addEventListener('DOMContentLoaded', function() {
                    try {
                      const tg = window.Telegram && window.Telegram.WebApp;
                      if (tg && tg.MainButton) tg.MainButton.onClick(checkout);
                      if (tg && tg.CloudStorage) {
                        tg.CloudStorage.getItem('cart', function(err, val) {
                          if (!err && val) {
                            try { counts = JSON.parse(val) || {}; render(); } catch (e) {}
                          }
                        });
                      }
                    } catch (e) {}
                  });
                  render();
                </script>
                """.trimIndent()
            }
            "booking" -> {
                val services = items.ifEmpty {
                    listOf("Консультация (30 мин)", "Экспресс-разбор (60 мин)", "VIP-сессия (90 мин)")
                }
                val optionsHtml = services.joinToString("") {
                    "<option value=\"${escapeHtml(it)}\">${escapeHtml(it)}</option>"
                }
                """
                <div class="card">
                  <label class="label">Услуга</label>
                  <select id="serviceSelect" class="input">$optionsHtml</select>
                  <label class="label">Удобное время</label>
                  <div class="slots">
                    <button class="slot active" onclick="pickSlot(this,'10:00')">10:00</button>
                    <button class="slot" onclick="pickSlot(this,'13:30')">13:30</button>
                    <button class="slot" onclick="pickSlot(this,'16:00')">16:00</button>
                    <button class="slot" onclick="pickSlot(this,'19:00')">19:00</button>
                  </div>
                  <label class="label">Комментарий</label>
                  <input id="noteInput" class="input" placeholder="Имя или пожелания..." />
                  <button class="btn-primary full" onclick="submitBooking()">$safeCta</button>
                </div>
                <script>
                  let selectedSlot = '10:00';
                  function pickSlot(btn, val) {
                    haptic('light');
                    selectedSlot = val;
                    document.querySelectorAll('.slot').forEach(b => b.classList.remove('active'));
                    btn.classList.add('active');
                  }
                  function submitBooking() {
                    const srv = document.getElementById('serviceSelect').value;
                    const note = document.getElementById('noteInput').value.trim();
                    hapticNotify('success');
                    sendBack('Запись: ' + srv + ' на ' + selectedSlot + (note ? ' (' + note + ')' : ''));
                  }
                </script>
                """.trimIndent()
            }
            "dashboard" -> {
                val metrics = items.ifEmpty {
                    listOf("Пользователи | 1 482", "Конверсия | 24.6%", "Доход Stars | 18 400 ★")
                }
                val cardsHtml = metrics.joinToString("") { raw ->
                    val p = raw.split("|", "—", ":").map { it.trim() }
                    val k = escapeHtml(p.firstOrNull().orEmpty())
                    val v = escapeHtml(p.getOrNull(1) ?: "OK")
                    "<div class=\"card metric\"><div class=\"muted\">$k</div><div class=\"big accent-text\">$v</div></div>"
                }
                """
                <div class="grid">$cardsHtml</div>
                <div class="card">
                  <div class="title">Активность за 7 дней</div>
                  <div class="bars">
                    <span style="height:42%"></span><span style="height:68%"></span><span style="height:55%"></span>
                    <span style="height:82%"></span><span style="height:74%"></span><span style="height:94%"></span><span style="height:88%"></span>
                  </div>
                  <button class="btn-primary full" onclick="haptic('medium');sendBack('Запрос отчёта: $safeTitle')">$safeCta</button>
                </div>
                """.trimIndent()
            }
            "quiz" -> {
                val questions = items.ifEmpty {
                    listOf("Нравится ли вам работать с Mini Apps?", "Планируете подключать оплату Stars?", "Нужна ли публикация в каталоге?")
                }
                val qJson = JSONArray(questions).toString()
                """
                <div id="quizRoot"></div>
                <button class="btn-primary full" onclick="submitQuiz()">$safeCta</button>
                <script>
                  const qs = $qJson;
                  let ans = {};
                  function renderQuiz() {
                    document.getElementById('quizRoot').innerHTML = qs.map((q, idx) =>
                      '<div class="card"><div class="title">' + (idx+1) + '. ' + escapeHtml(q) + '</div>' +
                      '<div class="slots">' +
                        '<button class="slot ' + (ans[idx]==='Да'?'active':'') + '" onclick="setAns(' + idx + ',\'Да\')">Да</button>' +
                        '<button class="slot ' + (ans[idx]==='Нет'?'active':'') + '" onclick="setAns(' + idx + ',\'Нет\')">Нет</button>' +
                        '<button class="slot ' + (ans[idx]==='Позже'?'active':'') + '" onclick="setAns(' + idx + ',\'Позже\')">Позже</button>' +
                      '</div></div>'
                    ).join('');
                  }
                  function setAns(idx, val) {
                    haptic('light');
                    ans[idx] = val;
                    try {
                      const tg = window.Telegram && window.Telegram.WebApp;
                      if (tg && tg.CloudStorage) tg.CloudStorage.setItem('quiz_ans', JSON.stringify(ans));
                    } catch (e) {}
                    renderQuiz();
                  }
                  function submitQuiz() {
                    hapticNotify('success');
                    const summary = qs.map((q,i) => (i+1) + ': ' + (ans[i] || 'Пропущено')).join('; ');
                    sendBack('Результаты квиза: ' + summary);
                  }
                  document.addEventListener('DOMContentLoaded', function() {
                    try {
                      const tg = window.Telegram && window.Telegram.WebApp;
                      if (tg && tg.CloudStorage) {
                        tg.CloudStorage.getItem('quiz_ans', function(err, val) {
                          if (!err && val) {
                            try { ans = JSON.parse(val) || {}; renderQuiz(); } catch (e) {}
                          }
                        });
                      }
                    } catch (e) {}
                  });
                  renderQuiz();
                </script>
                """.trimIndent()
            }
            "form" -> {
                """
                <div class="card">
                  <label class="label">Ваше имя</label>
                  <input id="fName" class="input" placeholder="Иван" />
                  <label class="label">Тема обращения</label>
                  <input id="fTopic" class="input" placeholder="Сотрудничество / Поддержка" />
                  <label class="label">Сообщение</label>
                  <textarea id="fMsg" class="input" rows="4" placeholder="Опишите ваш запрос..."></textarea>
                  <button class="btn-primary full" onclick="sendForm()">$safeCta</button>
                </div>
                <script>
                  function sendForm() {
                    const n = document.getElementById('fName').value.trim() || 'Аноним';
                    const t = document.getElementById('fTopic').value.trim() || 'Заявка';
                    const m = document.getElementById('fMsg').value.trim();
                    if (!m) { hapticNotify('warning'); notify('Введите сообщение'); return; }
                    hapticNotify('success');
                    sendBack('Заявка [' + t + '] от ' + n + ': ' + m);
                  }
                </script>
                """.trimIndent()
            }
            else -> {
                val safeCustom = customHtmlOverride.ifBlank {
                    """
                    <div class="card">
                      <div class="title">$safeTitle</div>
                      <p class="muted">$safeSubtitle</p>
                      <button class="btn-primary full" onclick="haptic('medium');sendBack('Запуск $safeTitle')">$safeCta</button>
                    </div>
                    """.trimIndent()
                }
                safeCustom
            }
        }

        return """
        <!doctype html>
        <html lang="ru">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
          <title>$safeTitle</title>
          <script src="https://telegram.org/js/telegram-web-app.js"></script>
          <style>
            :root {
              --accent: var(--tg-theme-button-color, $safeAccent);
              --bg: var(--tg-theme-bg-color, #17212b);
              --card: var(--tg-theme-section-bg-color, #1e2a38);
              --input-bg: var(--tg-theme-secondary-bg-color, #0e1621);
              --text: var(--tg-theme-text-color, #f3f6fa);
              --muted: var(--tg-theme-hint-color, #8ea1b8);
              --btn-text: var(--tg-theme-button-text-color, #ffffff);
              --border: rgba(128,150,180,0.14);
            }
            * { box-sizing: border-box; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; }
            body {
              margin: 0;
              padding: calc(16px + var(--tg-safe-area-inset-top, 0px)) 16px calc(24px + var(--tg-safe-area-inset-bottom, 0px));
              background: var(--bg);
              color: var(--text);
            }
            .hero { padding: 14px 16px; border-radius: 18px; background: linear-gradient(135deg, rgba(42,171,238,0.18), rgba(124,92,255,0.12)); border: 1px solid var(--border); margin-bottom: 14px; }
            .hero h1 { margin: 0 0 4px; font-size: 20px; }
            .user-pill { display: inline-block; margin-top: 8px; padding: 3px 9px; border-radius: 999px; background: var(--input-bg); color: var(--accent); font-size: 11px; font-weight: 600; }
            .card { background: var(--card); border: 1px solid var(--border); border-radius: 16px; padding: 14px; margin-bottom: 12px; }
            .row { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
            .grid { display: grid; grid-template-columns: repeat(2, 1fr); gap: 10px; margin-bottom: 12px; }
            .metric { margin-bottom: 0; }
            .title { font-weight: 600; font-size: 15px; margin-bottom: 4px; }
            .muted { color: var(--muted); font-size: 13px; }
            .big { font-size: 20px; font-weight: 700; margin-top: 4px; }
            .accent-text { color: var(--accent); }
            .label { display: block; font-size: 12px; color: var(--muted); margin: 8px 0 6px; }
            .input { width: 100%; padding: 11px 12px; border-radius: 12px; border: 1px solid var(--border); background: var(--input-bg); color: var(--text); font-size: 14px; outline: none; }
            .slots { display: flex; flex-wrap: wrap; gap: 8px; margin: 8px 0; }
            .slot { padding: 8px 14px; border-radius: 10px; border: 1px solid var(--border); background: var(--input-bg); color: var(--text); font-weight: 500; }
            .slot.active { background: var(--accent); color: var(--btn-text); border-color: var(--accent); }
            .qty { display: flex; align-items: center; gap: 10px; }
            .chip-btn { width: 32px; height: 32px; border-radius: 10px; border: 1px solid var(--border); background: var(--input-bg); color: var(--text); font-size: 16px; font-weight: 700; }
            .chip-btn.accent { background: var(--accent); border-color: var(--accent); color: var(--btn-text); }
            .btn-primary { padding: 12px 18px; border-radius: 12px; border: none; background: var(--accent); color: var(--btn-text); font-weight: 600; font-size: 15px; }
            .btn-primary.full { width: 100%; margin-top: 12px; }
            .summary-bar { display: flex; align-items: center; justify-content: space-between; background: var(--card); border: 1px solid var(--border); border-radius: 16px; padding: 12px 14px; margin-top: 8px; }
            .bars { display: flex; align-items: flex-end; gap: 8px; height: 90px; margin-top: 12px; }
            .bars span { flex: 1; border-radius: 6px 6px 2px 2px; background: var(--accent); opacity: 0.85; }
            #toast { position: fixed; left: 16px; right: 16px; bottom: 16px; padding: 12px 16px; border-radius: 12px; background: rgba(15,23,34,0.95); border: 1px solid var(--accent); color: #fff; font-size: 13px; display: none; text-align: center; z-index: 99; }
          </style>
        </head>
        <body>
          <div class="hero">
            <h1>$safeTitle</h1>
            <div class="muted">$safeSubtitle</div>
            <div id="userGreeting" class="user-pill" style="display:none"></div>
          </div>
          $bodyContent
          <div id="toast"></div>
          <script>
            (function initTelegramSdk() {
              try {
                const tg = window.Telegram && window.Telegram.WebApp;
                if (tg) {
                  tg.ready();
                  tg.expand();
                  const u = tg.initDataUnsafe && tg.initDataUnsafe.user;
                  const sp = tg.initDataUnsafe && tg.initDataUnsafe.start_param;
                  const pill = document.getElementById('userGreeting');
                  if (pill && (u || sp)) {
                    const namePart = u && u.first_name ? u.first_name : '';
                    const paramPart = sp ? (' • #' + sp) : '';
                    pill.innerText = (namePart || 'KuoteX') + paramPart;
                    pill.style.display = 'inline-block';
                  }
                }
              } catch (e) {}
            })();
            function haptic(style) {
              try {
                const tg = window.Telegram && window.Telegram.WebApp;
                if (tg && tg.HapticFeedback) tg.HapticFeedback.impactOccurred(style || 'light');
              } catch (e) {}
            }
            function hapticNotify(type) {
              try {
                const tg = window.Telegram && window.Telegram.WebApp;
                if (tg && tg.HapticFeedback) tg.HapticFeedback.notificationOccurred(type || 'success');
              } catch (e) {}
            }
            function escapeHtml(s) {
              return String(s).replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;');
            }
            function notify(msg) {
              const t = document.getElementById('toast');
              t.innerText = msg; t.style.display = 'block';
              setTimeout(() => { t.style.display = 'none'; }, 2400);
            }
            function sendBack(payload) {
              if (window.Telegram && window.Telegram.WebApp && typeof window.Telegram.WebApp.sendData === 'function') {
                window.Telegram.WebApp.sendData(payload);
              } else if (window.Android && typeof window.Android.sendData === 'function') {
                window.Android.sendData(payload);
              }
              notify('Отправлено в бот: ' + payload);
            }
          </script>
        </body>
        </html>
        """.trimIndent()
    }

    private fun escapeHtml(raw: String): String =
        raw.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
}
