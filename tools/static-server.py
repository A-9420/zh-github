#!/usr/bin/env python3
"""码仓 回归用静态服务器（多线程版）。

用途：回归用例与 regress.sh 共享同一个 659 KB 的主程序页面，标准库
`python3 -m http.server` 是单线程的，多个用例同时抓页面时会排队阻塞，
表现为 `Page.goto Timeout` 的假失败（技术债 T7/T13）。

用法：
    python3 tools/static-server.py 8899            # 监听 127.0.0.1:8899
    python3 tools/static-server.py 8899 --dir ROOT # 指定根目录（默认当前目录）

对上层行为与 http.server 一致：GET/HEAD 只读、不列目录外的路径、目录请求回 index 列表。
"""
import argparse
import functools
import http.server
import os
import socketserver
import sys


class Handler(http.server.SimpleHTTPRequestHandler):
    # 关掉每请求一行日志，避免污染回归输出
    def log_message(self, fmt, *args):
        pass

    def end_headers(self):
        # 回归里页面会被频繁 reload，禁掉缓存免得读到旧内容
        self.send_header("Cache-Control", "no-store")
        super().end_headers()


class Server(socketserver.ThreadingMixIn, http.server.HTTPServer):
    daemon_threads = True
    allow_reuse_address = True
    request_queue_size = 128


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("port", type=int)
    ap.add_argument("--bind", default="127.0.0.1")
    ap.add_argument("--dir", default=os.getcwd())
    a = ap.parse_args()
    handler = functools.partial(Handler, directory=a.dir)
    with Server((a.bind, a.port), handler) as httpd:
        try:
            httpd.serve_forever()
        except KeyboardInterrupt:
            pass
    return 0


if __name__ == "__main__":
    sys.exit(main())
