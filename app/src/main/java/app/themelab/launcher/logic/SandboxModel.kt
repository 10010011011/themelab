package app.themelab.launcher.logic

import java.util.Base64

/**
 * Data and isolation rules for the Web Sandbox widget.
 * Pure Kotlin so URL policies, encoding, and presets are unit tested on the JVM.
 */
data class SandboxData(
    val id: String,
    val title: String = "Web Sandbox",
    val html: String = SandboxSamples.PIXEL_FIRE,
    val allowWeb: Boolean = false,
    val paused: Boolean = false,
)

object SandboxPolicy {
    const val BASE_URL = "https://sandbox.themelab.local/"
    const val MAX_HTML_BYTES = 512 * 1024

    /**
     * Decides whether the sandbox WebView may navigate to [url].
     * Always blocks local file/content/intent escapes so sandboxed code cannot touch the phone or other apps.
     */
    fun allowNavigation(url: String, allowWeb: Boolean): Boolean {
        val low = url.trim().lowercase()
        if (low.isEmpty()) return false
        if (low == "about:blank" || low.startsWith(BASE_URL)) return true
        if (low.startsWith("data:") || low.startsWith("blob:")) return true
        if (low.startsWith("file:") || low.startsWith("content:") || low.startsWith("intent:") ||
            low.startsWith("tel:") || low.startsWith("sms:") || low.startsWith("mailto:") ||
            low.startsWith("market:") || low.startsWith("android-app:")
        ) return false
        if (low.startsWith("https://") || low.startsWith("http://")) return allowWeb
        return false
    }

    /** True if a subresource request (fetch, script, img, css) should be allowed. */
    fun allowResource(url: String, allowWeb: Boolean): Boolean {
        val low = url.trim().lowercase()
        if (low.startsWith(BASE_URL) || low.startsWith("data:") || low.startsWith("blob:") || low == "about:blank") return true
        if (low.startsWith("file:") || low.startsWith("content:")) return false
        if (low.startsWith("https://") || low.startsWith("http://")) return allowWeb
        return false
    }

    /** Wraps raw HTML snippets with safe defaults and injects CSP when web access is disabled. */
    fun wrapDocument(html: String, allowWeb: Boolean): String {
        val csp = if (allowWeb) {
            "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'self' https: data: blob: 'unsafe-inline' 'unsafe-eval'; object-src 'none'; base-uri 'self';\">"
        } else {
            "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; style-src 'unsafe-inline' data:; script-src 'unsafe-inline' 'unsafe-eval'; img-src data: blob:; font-src data:; connect-src 'none'; media-src data: blob:;\">"
        }
        val body = html.trim()
        val htmlMatch = Regex("<html(?:\\s[^>]*)?>", RegexOption.IGNORE_CASE).find(body)
        return if (htmlMatch != null) {
            val headMatch = Regex("<head(?:\\s[^>]*)?>", RegexOption.IGNORE_CASE).find(body)
            if (headMatch != null) {
                body.replaceRange(headMatch.range, "${headMatch.value}\n$csp")
            } else {
                body.replaceRange(htmlMatch.range, "${htmlMatch.value}\n<head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">$csp</head>")
            }
        } else {
            """<!doctype html><html><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,user-scalable=no">$csp<style>html,body{margin:0;padding:0;width:100%;height:100%;overflow:hidden;background:#0e0e12;color:#f4f4f6;font-family:system-ui,sans-serif;}</style></head><body>$body</body></html>"""
        }
    }
}

object SandboxCodec {
    private const val HEADER = "themelab-sandbox v1"

    fun clampHtml(html: String): String {
        val bytes = html.encodeToByteArray()
        if (bytes.size <= SandboxPolicy.MAX_HTML_BYTES) return html
        return bytes.decodeToString(0, SandboxPolicy.MAX_HTML_BYTES)
    }

    fun encode(items: Map<String, SandboxData>): String = buildString {
        appendLine(HEADER)
        items.toSortedMap().forEach { (id, data) ->
            val b64 = Base64.getEncoder().encodeToString(clampHtml(data.html).encodeToByteArray())
            appendLine("sb\t${Esc.enc(id)}\t${Esc.enc(data.title)}\t${if (data.allowWeb) 1 else 0}\t${if (data.paused) 1 else 0}\t$b64")
        }
    }

    fun decode(text: String): Map<String, SandboxData>? {
        val lines = text.lines()
        if (lines.firstOrNull()?.trim() != HEADER) return null
        val out = LinkedHashMap<String, SandboxData>()
        for (line in lines.drop(1)) {
            if (!line.startsWith("sb\t")) continue
            val p = line.split('\t')
            if (p.size < 6) continue
            val id = Esc.dec(p[1])
            val title = Esc.dec(p[2]).ifBlank { "Web Sandbox" }
            val allowWeb = p[3] != "0"
            val paused = p[4] == "1"
            val html = runCatching {
                val raw = Base64.getDecoder().decode(p[5])
                if (raw.size > SandboxPolicy.MAX_HTML_BYTES) raw.decodeToString(0, SandboxPolicy.MAX_HTML_BYTES) else raw.decodeToString()
            }.getOrDefault("")
            if (id.isNotEmpty()) out[id] = SandboxData(id, title, html, allowWeb, paused)
        }
        return out
    }
}

object SandboxSamples {
    const val PIXEL_FIRE = """<canvas id="c" style="width:100%;height:100%;image-rendering:pixelated;display:block"></canvas>
<script>
const c=document.getElementById('c'),x=c.getContext('2d');
const W=48,H=32;c.width=W;c.height=H;
let buf=new Uint8Array(W*H);
const pal=['#0d0b14','#1f0d1c','#46111c','#7a1c19','#b53017','#e05b16','#f58f1c','#ffcb3b','#fff5b8'];
function tick(){
  for(let i=0;i<W;i++) buf[(H-1)*W+i]=Math.random()>0.22?pal.length-1:Math.floor(Math.random()*5);
  for(let y=0;y<H-1;y++) for(let i=0;i<W;i++){
    const v=buf[(y+1)*W+((i+Math.floor(Math.random()*3)-1+W)%W)];
    buf[y*W+i]=Math.max(0,v-(Math.random()>0.48?1:0));
  }
  for(let y=0;y<H;y++) for(let i=0;i<W;i++){x.fillStyle=pal[buf[y*W+i]];x.fillRect(i,y,1,1);}
  setTimeout(()=>requestAnimationFrame(tick),75);
}
tick();
</script>"""

    const val MINI_GAME = """<div style="display:flex;flex-direction:column;height:100%;align-items:center;justify-content:center;gap:8px;user-select:none">
<div id="s" style="font-size:13px;opacity:.8">Score: 0 · Tap to jump</div>
<canvas id="g" width="260" height="120" style="background:#141722;border-radius:10px;max-width:94%"></canvas>
</div>
<script>
const c=document.getElementById('g'),x=c.getContext('2d'),s=document.getElementById('s');
let py=88,vy=0,ox=260,sc=0,dead=false;
document.body.addEventListener('pointerdown',()=>{if(dead){py=88;vy=0;ox=260;sc=0;dead=false;}else if(py>=88){vy=-9.5;}});
function loop(){
  x.clearRect(0,0,260,120);
  x.fillStyle='#2a3147';x.fillRect(0,104,260,2);
  if(!dead){vy+=0.55;py=Math.min(88,py+vy);ox-=3.2+Math.min(sc*0.15,3);if(ox<-16){ox=260;sc++;}}
  if(ox<48&&ox>22&&py>74)dead=true;
  x.fillStyle=dead?'#ff5a52':'#6fd39a';x.fillRect(30,py,16,16);
  x.fillStyle='#ffc53d';x.fillRect(ox,86,12,18);
  s.textContent=dead?'Game over · '+sc+' · Tap to retry':'Score: '+sc+' · Tap to jump';
  requestAnimationFrame(loop);
}
loop();
</script>"""

    const val LIVE_CLOCK = """<div style="display:flex;flex-direction:column;align-items:center;justify-content:center;height:100%;background:radial-gradient(circle at 30% 20%,#26324d,#0b0f18)">
<div id="t" style="font-size:42px;font-weight:700;letter-spacing:2px;font-variant-numeric:tabular-nums">00:00:00</div>
<div id="d" style="font-size:12px;opacity:.65;margin-top:4px;letter-spacing:1.5px"></div>
</div>
<script>
const t=document.getElementById('t'),d=document.getElementById('d');
function u(){const n=new Date();t.textContent=n.toLocaleTimeString([],{hour12:false});d.textContent=n.toDateString().toUpperCase();}
u();setInterval(u,1000);
</script>"""

    val all: List<Pair<String, String>> = listOf(
        "Pixel fire" to PIXEL_FIRE,
        "Mini jumper" to MINI_GAME,
        "Digital clock" to LIVE_CLOCK,
    )
}
