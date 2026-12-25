#!/usr/bin/env python3
"""A stand-in for an OpenAI-compatible speech-to-text server, for the screenshot run.

Shepit transcribes with the user's own provider. The emulator has neither a key nor a voice, so
capture.py points the app at this server ("Add your own server" in the provider settings). It
answers every transcription with the next canned note, whatever the audio holds.

    python3 mock_provider.py --port 8089

The emulator reaches the host as 10.0.2.2, so the base URL in the app is http://10.0.2.2:8089/v1/.
"""

import argparse
import itertools
import json
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

MODEL = "whisper-1"

# What the notes on the screenshots say. Made up; no real person or project.
NOTES = [
    "Idea for the talk: start with the lock screen. One tap, say the thought, and it is "
    "already a file in the vault before the phone is back in the pocket.",
    "Call Taras about the contract before Friday and forward the edits to section two.",
    "Groceries for Saturday: oat milk, lemons, coffee beans, and something for dinner.",
    "Book the train to Lviv for the weekend, and ask Marta whether she needs a ride from the station.",
    "Running ten minutes late, start without me. I will bring the slides.",
    "Remind me to water the plants on Sunday evening.",
]

_next_note = itertools.cycle(NOTES)


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def _send(self, status, body, content_type="application/json"):
        data = body if isinstance(body, bytes) else body.encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        if self.path.rstrip("/").endswith("/models"):
            self._send(200, json.dumps({"object": "list", "data": [{"id": MODEL, "object": "model"}]}))
        else:
            self._send(200, "{}")

    def do_POST(self):
        length = int(self.headers.get("Content-Length") or 0)
        body = self.rfile.read(length) if length else b""
        if "/audio/transcriptions" in self.path:
            text = next(_next_note)
            # The multipart form names the format the client wants back.
            if b'name="response_format"\r\n\r\ntext' in body:
                self._send(200, text, "text/plain; charset=utf-8")
            else:
                self._send(200, json.dumps({"text": text, "language": "english", "duration": 12.0, "segments": []}))
        elif "/chat/completions" in self.path:
            reply = {"choices": [{"index": 0, "message": {"role": "assistant", "content": "OK"}, "finish_reason": "stop"}]}
            self._send(200, json.dumps(reply))
        else:
            self._send(404, json.dumps({"error": {"message": "not mocked: " + self.path}}))

    def log_message(self, fmt, *args):
        sys.stderr.write("mock_provider: %s %s\n" % (self.command, self.path))


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--port", type=int, default=8089)
    args = parser.parse_args()
    ThreadingHTTPServer(("0.0.0.0", args.port), Handler).serve_forever()


if __name__ == "__main__":
    main()
