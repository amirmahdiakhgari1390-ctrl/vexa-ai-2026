export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const cors = {
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Headers": "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS"
    };

    if (request.method === "OPTIONS") {
      return new Response(null, { headers: cors });
    }

    const gemKey = String(env.GEMINI_API_KEY || "").trim();
    const groqKey = String(env.GROQ_API_KEY || "").trim();
    const orKey = String(env.OPENROUTER_API_KEY || "").trim();
    const tavilyKey = String(env.TAVILY_API_KEY || "").trim();
    const googleCseKey = String(env.GOOGLE_CSE_KEY || "").trim();
    const googleCseCx = String(env.GOOGLE_CSE_CX || "").trim();

    const SYSTEM_PROMPT = `تو Vexa AI هستی؛ دستیار دقیق، صادق و توانمند.
قوانین مهم:
- وقتی نتایج جستجو به تو داده می‌شود، فقط و فقط بر اساس همان نتایج جواب بده.
- منبع را ذکر کن.
- اطلاعات خارج از نتایج جستجو را اضافه نکن مگر اینکه خیلی بدیهی باشد.
- جواب را تمیز، ساختاریافته و مفید بنویس.
- زبان کاربر را رعایت کن.`;

    const OCR_PROMPT = `تصویر ارسال‌شده را با حداکثر دقت اسکن و بررسی کن:
1. تمام متن‌ها، اعداد، فرمول‌ها، جداول و جزئیات تصویر را دقیق بخوان و استخراج کن.
2. اگر در تصویر سوال، تست یا مسئله‌ای وجود دارد، هر سوال را شماره‌گذاری کن و پاسخ دقیق و مرحله‌به‌مرحله بده.
3. اگر در تصویر متنی با غلط املایی، دست‌خط ناخوانا یا نیاز به تمیزکاری وجود دارد، متن اصلاح‌شده و مرتب را هم ارائه بده.
4. زبان پاسخ را با زبان کاربر یا متن تصویر هماهنگ نگه دار.`;

    const fetchWithTimeout = async (targetUrl, options = {}, timeoutMs = 9000) => {
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), timeoutMs);
      try {
        return await fetch(targetUrl, { ...options, signal: controller.signal });
      } finally {
        clearTimeout(timer);
      }
    };

    const cleanText = (str = "") =>
      String(str)
        .replace(/<script[\s\S]*?<\/script>/gi, " ")
        .replace(/<style[\s\S]*?<\/style>/gi, " ")
        .replace(/<nav[\s\S]*?<\/nav>/gi, " ")
        .replace(/<footer[\s\S]*?<\/footer>/gi, " ")
        .replace(/<header[\s\S]*?<\/header>/gi, " ")
        .replace(/<[^>]+>/g, " ")
        .replace(/&nbsp;/g, " ")
        .replace(/&amp;/g, "&")
        .replace(/&lt;/g, "<")
        .replace(/&gt;/g, ">")
        .replace(/&quot;/g, '"')
        .replace(/&#39;/g, "'")
        .replace(/\s+/g, " ")
        .trim();

    const callGemini = async (endpointPath, bodyObj, timeoutMs = 26000) => {
      if (!gemKey) return { ok: false, status: 401, raw: "Missing GEMINI_API_KEY" };
      const cleanEp = endpointPath.replace(/^\/+/, "");
      const baseUrl = `https://generativelanguage.googleapis.com/v1beta/${cleanEp}`;
      const sep = baseUrl.includes("?") ? "&" : "?";
      const candidates = [
        { url: `${baseUrl}${sep}key=${encodeURIComponent(gemKey)}`, headers: { "Content-Type": "application/json" } },
        { url: baseUrl, headers: { "Content-Type": "application/json", "Authorization": `Bearer ${gemKey}`, "x-goog-api-key": gemKey } }
      ];
      let lastStatus = 502, lastRaw = "";
      for (const c of candidates) {
        try {
          const res = await fetchWithTimeout(c.url, { method: "POST", headers: c.headers, body: JSON.stringify(bodyObj) }, timeoutMs);
          const raw = await res.text();
          lastStatus = res.status;
          lastRaw = raw;
          if (res.ok) return { ok: true, status: res.status, raw };
          if (res.status !== 401 && res.status !== 403) return { ok: false, status: res.status, raw };
        } catch (e) {
          lastRaw = String(e?.message || e);
        }
      }
      return { ok: false, status: lastStatus, raw: lastRaw };
    };

    const base64ImageResponse = (base64Str, mimeType = "image/png") => {
      const cleaned = String(base64Str || "").replace(/^data:image\/[a-zA-Z0-9.+-]+;base64,/, "").trim();
      const bin = atob(cleaned);
      const bytes = new Uint8Array(bin.length);
      for (let i = 0; i < bin.length; i++) bytes[i] = bin.charCodeAt(i);
      return new Response(bytes, {
        status: 200,
        headers: { ...cors, "Content-Type": mimeType, "Cache-Control": "no-store" }
      });
    };

    const openAiCompletionResponse = (contentText, idPrefix = "vexa") =>
      new Response(JSON.stringify({
        id: `${idPrefix}-${Date.now()}`,
        object: "chat.completion",
        choices: [{ index: 0, message: { role: "assistant", content: contentText }, finish_reason: "stop" }]
      }), { status: 200, headers: { ...cors, "Content-Type": "application/json; charset=utf-8" } });

    const normalizeImageUrl = (raw) => {
      if (!raw) return "";
      if (typeof raw === "string") {
        const s = raw.trim();
        if (s.startsWith("data:image/")) return s;
        if (/^[A-Za-z0-9+/=]{120,}$/.test(s.replace(/\s+/g, ""))) {
          return `data:image/jpeg;base64,${s.replace(/\s+/g, "")}`;
        }
        return s;
      }
      if (typeof raw === "object") {
        if (typeof raw.url === "string") return normalizeImageUrl(raw.url);
        if (typeof raw.b64_json === "string") return `data:image/png;base64,${raw.b64_json}`;
        if (typeof raw.base64 === "string") {
          const mime = raw.mimeType || raw.mime_type || "image/jpeg";
          return `data:${mime};base64,${raw.base64}`;
        }
      }
      return "";
    };

    const extractImageFromPart = (part) => {
      if (!part || typeof part !== "object") return "";
      if (part.type === "image_url") return normalizeImageUrl(part.image_url);
      if (part.type === "input_image") return normalizeImageUrl(part.image_url || part.image || part);
      if (part.inlineData?.data) {
        return `data:${part.inlineData.mimeType || "image/jpeg"};base64,${part.inlineData.data}`;
      }
      if (part.inline_data?.data) {
        return `data:${part.inline_data.mime_type || "image/jpeg"};base64,${part.inline_data.data}`;
      }
      return "";
    };

    const messageHasImage = (msg) => {
      if (!msg || typeof msg !== "object") return false;
      if (Array.isArray(msg.content) && msg.content.some(p => extractImageFromPart(p).length > 0)) return true;
      if (Array.isArray(msg.images) && msg.images.some(img => normalizeImageUrl(img).length > 0)) return true;
      return false;
    };

    const toGeminiContents = (msgs, extraSystemText = "") => {
      let systemText = SYSTEM_PROMPT + (extraSystemText ? "\n\n" + extraSystemText : "");
      const contents = [];
      for (const msg of (Array.isArray(msgs) ? msgs : [])) {
        if (msg?.role === "system") {
          systemText += "\n" + (typeof msg.content === "string" ? msg.content : "");
          continue;
        }
        const gemRole = msg?.role === "assistant" ? "model" : "user";
        const parts = [];
        if (typeof msg?.content === "string" && msg.content.trim()) {
          parts.push({ text: msg.content.trim() });
        } else if (Array.isArray(msg?.content)) {
          for (const item of msg.content) {
            if (item?.type === "text" && item.text?.trim()) {
              parts.push({ text: item.text.trim() });
            } else {
              const imgData = extractImageFromPart(item);
              if (imgData) {
                const match = imgData.match(/^data:(image\/[a-zA-Z0-9.+-]+);base64,(.+)$/);
                if (match) parts.push({ inlineData: { mimeType: match[1], data: match[2] } });
              }
            }
          }
        }
        if (Array.isArray(msg?.images)) {
          for (const img of msg.images) {
            const imgData = normalizeImageUrl(img);
            const match = imgData.match(/^data:(image\/[a-zA-Z0-9.+-]+);base64,(.+)$/);
            if (match) parts.push({ inlineData: { mimeType: match[1], data: match[2] } });
          }
        }
        if (parts.length) contents.push({ role: gemRole, parts });
      }
      return { systemText: systemText.trim(), contents };
    };

    const generateStructuredOutline = async (topic, docType, extraContext = "") => {
      const promptByType = {
        pptx: `یک ارائه پاورپوینت حرفه‌ای، منظم و جذاب درباره «${topic}» طراحی کن.
برای هر اسلاید دقیقاً این قالب را بده:
### اسلاید [شماره]: [عنوان اسلاید]
- **نکات کلیدی:** 3 تا 5 نکته کوتاه، کاربردی و شفاف
- **پیشنهاد بصری/چیدمان:** توضیح کوتاه چیدمان یا نمودار مناسب همان اسلاید
حداقل 6 اسلاید شامل مقدمه، مفاهیم اصلی، کاربردها/مزایا، چالش‌ها/راهکارها و جمع‌بندی بنویس.`,
        docx: `یک سند/فایل ورد (DOCX) حرفه‌ای، کامل و ساختاریافته درباره «${topic}» بنویس.
شامل:
# عنوان اصلی سند
## مقدمه و هدف
## بخش‌های اصلی با تیترهای واضح و پاراگراف‌های روان
## نکات مهم و چک‌لیست اجرایی
## جمع‌بندی نهایی`,
        xlsx: `برای موضوع «${topic}» یک ساختار جدول/اکسل (XLSX) دقیق و کاربردی بساز.
یک جدول مارک‌داون تمیز با ستون‌های مناسب بنویس و در پایان توضیح کوتاه درباره فرمول‌ها یا دسته‌بندی ستون‌ها بده.`
      };

      const sys = `${SYSTEM_PROMPT}\n${extraContext}`;
      const userPrompt = promptByType[docType] || promptByType.docx;

      if (gemKey) {
        const { systemText, contents } = toGeminiContents([{ role: "user", content: userPrompt }], sys);
        for (const ep of ["models/gemini-2.5-flash:generateContent", "models/gemini-2.0-flash:generateContent"]) {
          const res = await callGemini(ep, {
            contents,
            systemInstruction: { parts: [{ text: systemText }] },
            generationConfig: { temperature: 0.35 }
          }, 26000);
          if (res.ok) {
            try {
              const j = JSON.parse(res.raw);
              const t = (j?.candidates?.[0]?.content?.parts || []).map(p => p.text || "").join("").trim();
              if (t) return t;
            } catch (_) {}
          }
        }
      }

      if (groqKey) {
        try {
          const res = await fetchWithTimeout("https://api.groq.com/openai/v1/chat/completions", {
            method: "POST",
            headers: { "Content-Type": "application/json", "Authorization": `Bearer ${groqKey}` },
            body: JSON.stringify({
              model: "llama-3.3-70b-versatile",
              messages: [
                { role: "system", content: sys },
                { role: "user", content: userPrompt }
              ],
              temperature: 0.35,
              max_tokens: 3500
            })
          }, 22000);
          if (res.ok) {
            const j = await res.json();
            const t = j?.choices?.[0]?.message?.content?.trim();
            if (t) return t;
          }
        } catch (_) {}
      }

      if (orKey) {
        for (const m of ["deepseek/deepseek-chat-v3-0324:free", "qwen/qwen3-235b-a22b:free", "meta-llama/llama-3.3-70b-instruct:free"]) {
          try {
            const res = await fetchWithTimeout("https://openrouter.ai/api/v1/chat/completions", {
              method: "POST",
              headers: {
                "Content-Type": "application/json",
                "Authorization": `Bearer ${orKey}`,
                "HTTP-Referer": "https://vexa-ai.app",
                "X-Title": "Vexa AI"
              },
              body: JSON.stringify({
                model: m,
                messages: [
                  { role: "system", content: sys },
                  { role: "user", content: userPrompt }
                ],
                temperature: 0.35
              })
            }, 18000);
            if (res.ok) {
              const j = await res.json();
              const t = j?.choices?.[0]?.message?.content?.trim();
              if (t) return t;
            }
          } catch (_) {}
        }
      }

      return "";
    };

    const performDeepSearch = async (query) => {
      const results = [];
      const seen = new Set();

      const add = (title, snippet, link = "") => {
        const t = cleanText(title);
        const s = cleanText(snippet).slice(0, 900);
        const l = String(link || "").trim();
        if (!t && !s) return;
        if (l && seen.has(l)) return;
        if (l) seen.add(l);
        results.push({ title: t || "نتیجه", snippet: s, link: l });
      };

      const tasks = [];

      if (tavilyKey) {
        tasks.push((async () => {
          try {
            const res = await fetchWithTimeout("https://api.tavily.com/search", {
              method: "POST",
              headers: { "Content-Type": "application/json", "Authorization": `Bearer ${tavilyKey}` },
              body: JSON.stringify({
                query,
                search_depth: "advanced",
                max_results: 8,
                include_answer: true,
                include_raw_content: false
              })
            }, 6000);
            if (res.ok) {
              const data = await res.json();
              if (data.answer) add("خلاصه هوشمند", data.answer, "");
              for (const item of (data.results || []).slice(0, 7)) {
                add(item.title || "", item.content || item.snippet || "", item.url || "");
              }
            }
          } catch (_) {}
        })());
      }

      if (googleCseKey && googleCseCx) {
        tasks.push((async () => {
          try {
            const gUrl = `https://www.googleapis.com/customsearch/v1?key=${encodeURIComponent(googleCseKey)}&cx=${encodeURIComponent(googleCseCx)}&q=${encodeURIComponent(query)}&num=6`;
            const res = await fetchWithTimeout(gUrl, { headers: { Accept: "application/json" } }, 4500);
            if (res.ok) {
              const data = await res.json();
              for (const item of (data.items || []).slice(0, 6)) {
                add(item.title || "", item.snippet || "", item.link || "");
              }
            }
          } catch (_) {}
        })());
      }

      if (/(قیمت|خرید|دیجی|ترب|تومان|تومن|ارزان)/i.test(query)) {
        tasks.push((async () => {
          try {
            const core = query.replace(/(قیمت|خرید|دیجی کالا|دیجی‌کالا|از چند|چنده|چند است|تومان|تومن)/gi, " ").trim();
            const dkUrl = `https://api.digikala.com/v1/search/?q=${encodeURIComponent(core)}&sort=7&page=1`;
            const res = await fetchWithTimeout(dkUrl, { headers: { "User-Agent": "Mozilla/5.0", Accept: "application/json" } }, 4000);
            if (res.ok) {
              const data = await res.json();
              const products = (data?.data?.products || []).filter(p => p?.default_variant?.price?.selling_price > 0).slice(0, 5);
              if (products.length) {
                const text = products.map((p, i) => {
                  const price = Math.round(p.default_variant.price.selling_price / 10).toLocaleString("en-US");
                  return `${i + 1}. ${p.title_fa} → ${price} تومان`;
                }).join("\n");
                add("قیمت‌های فعلی دیجی‌کالا", text, `https://www.digikala.com/search/?q=${encodeURIComponent(core)}`);
              }
            }
          } catch (_) {}
        })());
      }

      await Promise.allSettled(tasks);

      const thinItems = results.filter(r => r.link && r.link.startsWith("http") && (!r.snippet || r.snippet.length < 140)).slice(0, 2);
      for (const item of thinItems) {
        try {
          const pageRes = await fetchWithTimeout(item.link, {
            headers: { "User-Agent": "Mozilla/5.0 (compatible; VexaAI/2.5)" }
          }, 3500);
          if (pageRes.ok) {
            const html = await pageRes.text();
            const text = cleanText(html).slice(0, 700);
            if (text.length > 120) {
              item.snippet = item.snippet ? `${item.snippet} | ${text}` : text;
            }
          }
        } catch (_) {}
      }

      return results.slice(0, 10);
    };

    const needsSearch = (messages) => {
      const last = [...messages].reverse().find(m => m.role === "user");
      const text = typeof last?.content === "string"
        ? last.content
        : (Array.isArray(last?.content) ? last.content.filter(p => p.type === "text").map(p => p.text).join(" ") : "");
      return /(جستجو|سرچ|قیمت|خرید|اخبار|خبر|آخرین|به‌روز|امروز|الان|جدید|نرخ|طلا|دلار|سکه|چه خبر|نتیجه|مسابقه)/i.test(text || "");
    };

    if (url.pathname === "/doc") {
      let type = (url.searchParams.get("type") || "pptx").toLowerCase().trim();
      let topic = (url.searchParams.get("topic") || url.searchParams.get("prompt") || "").trim();

      if (request.method === "POST") {
        try {
          const dBody = await request.json();
          if (dBody.type) type = String(dBody.type).toLowerCase().trim();
          topic = String(dBody.topic || dBody.prompt || topic || "").trim();
        } catch (_) {}
      }

      if (!["pptx", "docx", "xlsx"].includes(type)) type = "pptx";
      if (!topic) {
        return new Response(JSON.stringify({ error: "Missing topic" }), {
          status: 400, headers: { ...cors, "Content-Type": "application/json; charset=utf-8" }
        });
      }

      const content = await generateStructuredOutline(topic, type);
      if (!content) {
        return new Response(JSON.stringify({ error: "Failed to generate document content" }), {
          status: 502, headers: { ...cors, "Content-Type": "application/json; charset=utf-8" }
        });
      }

      return new Response(JSON.stringify({ type, topic, content }), {
        status: 200,
        headers: { ...cors, "Content-Type": "application/json; charset=utf-8" }
      });
    }

    if (url.pathname === "/image") {
      let rawPrompt = (url.searchParams.get("prompt") || "").trim();
      let refImage = "";
      let aspectRatio = (url.searchParams.get("aspect_ratio") || "1:1").trim();

      if (request.method === "POST") {
        try {
          const body = await request.json();
          rawPrompt = String(body.prompt || rawPrompt || "").trim();
          refImage = normalizeImageUrl(body.image || body.image_url || "");
          if (body.aspect_ratio) aspectRatio = String(body.aspect_ratio).trim();
        } catch (_) {}
      }

      if (!rawPrompt && !refImage) {
        return new Response(JSON.stringify({ error: "Missing prompt" }), { status: 400, headers: { ...cors, "Content-Type": "application/json" } });
      }

      const promptText = rawPrompt || "Enhance this image accurately while preserving the subject";
      const seed = parseInt(url.searchParams.get("seed") || String(Math.floor(Math.random() * 99999)), 10) || 42;
      let diag = "";

      if (gemKey) {
        const models = [
          "models/gemini-2.5-flash-image:generateContent",
          "models/gemini-2.0-flash-preview-image-generation:generateContent"
        ];
        for (const ep of models) {
          const parts = [];
          const match = refImage.match(/^data:(image\/[a-zA-Z0-9.+-]+);base64,(.+)$/);
          if (match) parts.push({ inlineData: { mimeType: match[1], data: match[2] } });
          parts.push({ text: promptText });

          const resp = await callGemini(ep, {
            contents: [{ role: "user", parts }],
            generationConfig: { responseModalities: ["IMAGE", "TEXT"], imageConfig: { aspectRatio } }
          }, 28000);

          if (resp.ok) {
            try {
              const json = JSON.parse(resp.raw);
              for (const p of (json?.candidates?.[0]?.content?.parts || [])) {
                const inline = p?.inlineData || p?.inline_data;
                if (inline?.data) return base64ImageResponse(inline.data, inline.mimeType || "image/png");
              }
            } catch (e) { diag = `parse:${e}`; }
          } else diag = `${ep}:${resp.status}`;
        }
      }

      if (env.AI) {
        try {
          const result = await env.AI.run("@cf/black-forest-labs/flux-1-schnell", {
            prompt: promptText.slice(0, 1900),
            steps: 4,
            seed
          });
          if (result?.image) return base64ImageResponse(result.image, "image/jpeg");
          if (result instanceof ReadableStream || result instanceof ArrayBuffer) {
            return new Response(result, { status: 200, headers: { ...cors, "Content-Type": "image/png" } });
          }
        } catch (_) {}
      }

      const enc = encodeURIComponent(promptText.slice(0, 1100));
      for (const extra of ["&enhance=true", ""]) {
        try {
          const fUrl = `https://image.pollinations.ai/prompt/${enc}?width=1024&height=1024&seed=${seed}&nologo=true&model=flux${extra}`;
          const res = await fetchWithTimeout(fUrl, { headers: { Accept: "image/*", "User-Agent": "Mozilla/5.0" } }, 20000);
          if (res.ok) {
            const buf = await res.arrayBuffer();
            if (buf.byteLength > 4000) {
              return new Response(buf, {
                status: 200,
                headers: { ...cors, "Content-Type": res.headers.get("content-type") || "image/jpeg", "Cache-Control": "no-store" }
              });
            }
          }
        } catch (_) {}
      }

      return new Response(JSON.stringify({ error: "Image generation failed", diag }), {
        status: 503, headers: { ...cors, "Content-Type": "application/json" }
      });
    }

    if (url.pathname === "/video/status") {
      const opName = (url.searchParams.get("name") || "").trim();
      if (!opName) {
        return new Response(JSON.stringify({ error: "Missing operation name" }), {
          status: 400, headers: { ...cors, "Content-Type": "application/json; charset=utf-8" }
        });
      }
      const cleanOp = opName.replace(/^\/+/, "");
      const sep = cleanOp.includes("?") ? "&" : "?";
      const statusUrl = `https://generativelanguage.googleapis.com/v1beta/${cleanOp}${sep}key=${encodeURIComponent(gemKey)}`;
      try {
        const sRes = await fetchWithTimeout(statusUrl, { method: "GET" }, 12000);
        const sRaw = await sRes.text();
        return new Response(sRaw, {
          status: sRes.status, headers: { ...cors, "Content-Type": "application/json; charset=utf-8" }
        });
      } catch (e) {
        return new Response(JSON.stringify({ error: String(e?.message || e) }), {
          status: 502, headers: { ...cors, "Content-Type": "application/json; charset=utf-8" }
        });
      }
    }

    if (url.pathname === "/video") {
      let rawPrompt = (url.searchParams.get("prompt") || "").trim();
      let aspectRatio = (url.searchParams.get("aspect_ratio") || "16:9").trim();
      let imageDataUrl = "";

      if (request.method === "POST") {
        try {
          const vBody = await request.json();
          rawPrompt = String(vBody.prompt || rawPrompt || "").trim();
          if (vBody.aspect_ratio) aspectRatio = String(vBody.aspect_ratio).trim();
          imageDataUrl = normalizeImageUrl(vBody.image || vBody.image_url || "");
        } catch (_) {}
      }

      if (!rawPrompt && !imageDataUrl) {
        return new Response(JSON.stringify({ error: "Missing prompt" }), {
          status: 400, headers: { ...cors, "Content-Type": "application/json; charset=utf-8" }
        });
      }

      const videoPrompt = rawPrompt || "Animate the scene smoothly as requested";
      let gemVidDiag = "";

      if (gemKey) {
        const videoCandidates = [
          {
            path: "models/gemini-omni-1.2-flash:predictLongRunning",
            body: {
              instances: [
                {
                  prompt: videoPrompt,
                  ...(imageDataUrl.startsWith("data:image/")
                    ? {
                        image: {
                          bytesBase64Encoded: imageDataUrl.split(",")[1] || "",
                          mimeType: (imageDataUrl.match(/^data:(image\/[a-zA-Z0-9.+-]+);base64,/) || [])[1] || "image/png"
                        }
                      }
                    : {})
                }
              ],
              parameters: { aspectRatio }
            }
          },
          {
            path: "models/gemini-omni-1.1-flash:predictLongRunning",
            body: {
              instances: [{ prompt: videoPrompt }],
              parameters: { aspectRatio }
            }
          }
        ];

        for (const cand of videoCandidates) {
          const vResp = await callGemini(cand.path, cand.body, 22000);
          if (vResp.ok) {
            try {
              const vJson = JSON.parse(vResp.raw);
              return new Response(
                JSON.stringify({
                  status: vJson?.done ? "completed" : "processing",
                  operationName: vJson?.name || "",
                  raw: vJson
                }),
                { status: 200, headers: { ...cors, "Content-Type": "application/json; charset=utf-8" } }
              );
            } catch (e) {
              gemVidDiag = `parse-err: ${String(e)}`;
            }
          } else {
            gemVidDiag = `${cand.path} -> HTTP ${vResp.status}: ${String(vResp.raw || "").slice(0, 180)}`;
          }
        }
      } else {
        gemVidDiag = "missing-GEMINI_API_KEY";
      }

      return new Response(
        JSON.stringify({ error: "Video endpoint failed or unsupported with this key", gemVidDiag }),
        { status: 503, headers: { ...cors, "Content-Type": "application/json; charset=utf-8" } }
      );
    }

    if (url.pathname === "/search") {
      const q = (url.searchParams.get("q") || "").trim();
      if (!q) return new Response(JSON.stringify({ error: "Missing query" }), { status: 400, headers: { ...cors, "Content-Type": "application/json" } });
      const results = await performDeepSearch(q);
      return new Response(JSON.stringify({ query: q, results }), { status: 200, headers: { ...cors, "Content-Type": "application/json; charset=utf-8" } });
    }

    if (request.method !== "POST") {
      return new Response(JSON.stringify({
        status: "Vexa AI 2.5",
        features: ["deep search", "ocr/vision", "image", "video", "pptx/docx/xlsx"]
      }), {
        status: 200, headers: { ...cors, "Content-Type": "application/json" }
      });
    }

    let reqData = {};
    try { reqData = await request.json(); } catch (_) {
      return new Response(JSON.stringify({ error: "Invalid JSON" }), { status: 400, headers: { ...cors, "Content-Type": "application/json" } });
    }

    const messages = Array.isArray(reqData.messages) ? reqData.messages : [];
    const hasImage = messages.some(messageHasImage);

    const lastUserMsg = [...messages].reverse().find(m => m?.role === "user");
    const lastUserText = typeof lastUserMsg?.content === "string"
      ? lastUserMsg.content
      : (Array.isArray(lastUserMsg?.content)
          ? lastUserMsg.content.filter(p => p?.type === "text").map(p => p.text || "").join(" ")
          : "");

    if (!hasImage && lastUserText.trim()) {
      const lowerText = lastUserText.toLowerCase();
      const wantsPptx = /(پاورپوینت|پاور پوینت|اسلاید|ارائه|powerpoint|pptx|slide)/i.test(lowerText);
      const wantsDocx = /(فایل ورد|ورد|مقاله|گزارش|مستند|word|docx)/i.test(lowerText);
      const wantsXlsx = /(فایل اکسل|اکسل|جدول|بودجه|لیست قیمت|excel|xlsx|spreadsheet)/i.test(lowerText);

      if (wantsPptx || wantsDocx || wantsXlsx) {
        const docType = wantsPptx ? "pptx" : (wantsXlsx ? "xlsx" : "docx");
        const docContent = await generateStructuredOutline(lastUserText.trim(), docType);
        if (docContent) {
          return openAiCompletionResponse(docContent, `doc-${docType}`);
        }
      }
    }

    let searchContext = "";
    if (!hasImage && needsSearch(messages)) {
      if (lastUserText.trim().length > 3) {
        const results = await performDeepSearch(lastUserText.trim());
        if (results.length) {
          searchContext = "\n\n[نتایج جستجوی عمیق - فقط از این اطلاعات استفاده کن و منبع بده]\n";
          results.forEach((r, i) => {
            searchContext += `\n${i + 1}. ${r.title}\n${r.snippet}${r.link ? `\nلینک: ${r.link}` : ""}\n`;
          });
        }
      }
    }

    const extra = searchContext + (hasImage ? `\n${OCR_PROMPT}` : "");

    if (gemKey) {
      const { systemText, contents } = toGeminiContents(messages, extra);
      for (const ep of ["models/gemini-2.5-flash:generateContent", "models/gemini-2.0-flash:generateContent"]) {
        const body = {
          contents,
          generationConfig: { temperature: hasImage ? 0.15 : 0.35 }
        };
        if (systemText) body.systemInstruction = { parts: [{ text: systemText }] };
        const res = await callGemini(ep, body, 26000);
        if (res.ok) {
          try {
            const json = JSON.parse(res.raw);
            const text = (json?.candidates?.[0]?.content?.parts || []).map(p => p.text || "").join("").trim();
            if (text) return openAiCompletionResponse(text, "gem");
          } catch (_) {}
        }
      }
    }

    if (groqKey) {
      try {
        const msgs = [{ role: "system", content: SYSTEM_PROMPT + extra }, ...messages.filter(m => m.role !== "system")];
        const groqModel = hasImage ? "meta-llama/llama-4-scout-17b-16e-instruct" : "llama-3.3-70b-versatile";
        const res = await fetchWithTimeout("https://api.groq.com/openai/v1/chat/completions", {
          method: "POST",
          headers: { "Content-Type": "application/json", "Authorization": `Bearer ${groqKey}` },
          body: JSON.stringify({
            model: groqModel,
            messages: msgs,
            temperature: hasImage ? 0.15 : 0.35,
            max_tokens: 4096
          })
        }, 22000);
        if (res.ok) {
          const json = await res.json();
          const text = json?.choices?.[0]?.message?.content?.trim();
          if (text) return openAiCompletionResponse(text, "groq");
        }
      } catch (_) {}
    }

    if (orKey) {
      const orMsgs = [{ role: "system", content: SYSTEM_PROMPT + extra }, ...messages.filter(m => m.role !== "system")];
      const orModels = hasImage
        ? ["google/gemma-3-27b-it:free", "openrouter/free", "meta-llama/llama-3.3-70b-instruct:free"]
        : ["deepseek/deepseek-chat-v3-0324:free", "qwen/qwen3-235b-a22b:free", "meta-llama/llama-3.3-70b-instruct:free"];
      for (const model of orModels) {
        try {
          const res = await fetchWithTimeout("https://openrouter.ai/api/v1/chat/completions", {
            method: "POST",
            headers: {
              "Content-Type": "application/json",
              "Authorization": `Bearer ${orKey}`,
              "HTTP-Referer": "https://vexa-ai.app",
              "X-Title": "Vexa AI"
            },
            body: JSON.stringify({ model, messages: orMsgs, temperature: hasImage ? 0.15 : 0.35 })
          }, 18000);
          if (res.ok) {
            const json = await res.json();
            if (json?.choices?.[0]?.message?.content?.trim()) {
              return new Response(JSON.stringify(json), { status: 200, headers: { ...cors, "Content-Type": "application/json" } });
            }
          }
        } catch (_) {}
      }
    }

    return new Response(JSON.stringify({ error: "All providers failed" }), {
      status: 502, headers: { ...cors, "Content-Type": "application/json" }
    });
  }
};
