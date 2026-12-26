"""把一段话变成声音，手机上点播放时用。这里用 macOS 自带的 say；想换别的语音合成，保持 stream 的样子就行。"""
import os, subprocess, tempfile, wave
import conf
def stream(text):
    """先给出采样率，再一块块给出声音（16 位、单声道）；做不到就抛 OSError"""
    if not conf.VOICE: raise OSError("没有打开朗读")
    with tempfile.TemporaryDirectory(prefix="kiminai-say-") as d:
        p = d + "/a.wav"
        r = subprocess.run(["/usr/bin/say", "-v", conf.VOICE, "-f", "-", "-o", p, "--file-format=WAVE", "--data-format=LEI16@24000"], input=text.encode(), capture_output=True, timeout=120)
        if r.returncode or not os.path.exists(p): raise OSError("say 没有成功：" + r.stderr.decode(errors="replace").strip()[:120])
        with wave.open(p, "rb") as w:
            yield w.getframerate()
            while True:
                b = w.readframes(12000)
                if not b: return
                yield b
