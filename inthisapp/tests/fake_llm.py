"""a pretend openai server on port 8765 that makes the mistakes real models make"""
import json
from http.server import BaseHTTPRequestHandler, HTTPServer

person = {"model": "witch", "name": "Fig", "position": "left", "action": "talk", "emotion": "happy", "prop": "none"}
scene = {"location": "diner", "time": "day", "weather": "none", "camera": "wide", "narration": "in this town, it works.", "characters": [person]}
good = {"title": "Good", "kind": "town", "rule": "x", "genre": "comedy", "mood": "silly", "scenes": [scene] * 5}
bad = {**good, "scenes": [{**scene, "location": "moon_base"}] * 5}


class Fake(BaseHTTPRequestHandler):
    def send(self, code, data):
        body = json.dumps(data).encode()
        self.send_response(code)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        self.send(200, {"data": [{"id": "one"}, {"id": "two"}]})

    def do_POST(self):
        q = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        if q["model"] == "denied":
            return self.send(401, {"error": {"message": "bad key"}})
        if "response_format" in q:
            return self.send(400, {"error": {"message": "unknown field response_format"}})
        turn = len(q["messages"]) // 2
        text = "sure! ```json\n{oops" if turn == 1 else json.dumps(good if turn == 3 and q["model"] == "good-later" else bad)
        self.send(200, {"choices": [{"message": {"content": text}}]})

    def log_message(self, *a):
        pass


HTTPServer(("127.0.0.1", 8765), Fake).serve_forever()
