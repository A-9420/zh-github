#!/usr/bin/env python3
"""把刚打出来的 APK 追加进 release-index.json（仓库根），供码仓发布页与钥匙箱直接读指纹。

用法（CI 与本机发布共用）：
    GH_TOKEN=xxx python3 tools/merge-release-index.py dist/macang-v6.10.0.apk v6.10.0
仓库默认取 GITHUB_REPOSITORY，本机可用 --repo A-9420/zh-github 指定。
"""
import base64
import hashlib
import json
import os
import sys
import urllib.request

API = 'https://api.github.com'


def call(method, url, token, body=None):
    data = None if body is None else json.dumps(body).encode()
    h = {'Authorization': 'Bearer ' + token, 'Accept': 'application/vnd.github+json',
         'User-Agent': 'macang'}
    if data is not None:
        h['Content-Type'] = 'application/json'
    req = urllib.request.Request(url, data=data, headers=h, method=method)
    with urllib.request.urlopen(req, timeout=60) as resp:
        return json.loads(resp.read().decode() or '{}')


def main(argv):
    files = [a for a in argv[1:] if a.endswith('.apk')]
    tags = [a for a in argv[1:] if a.startswith('v')]
    if not files or not tags:
        print('用法: merge-release-index.py <apk...> <tag>', file=sys.stderr)
        return 2
    tag = tags[-1]
    token = os.environ.get('GH_TOKEN') or os.environ.get('GITHUB_TOKEN') or ''
    if not token:
        print('缺少 GH_TOKEN', file=sys.stderr)
        return 2
    repo = os.environ.get('GITHUB_REPOSITORY', 'A-9420/zh-github')

    try:
        cur = call('GET', '%s/repos/%s/contents/release-index.json' % (API, repo), token)
        idx = json.loads(base64.b64decode(cur['content']).decode())
        file_sha = cur['sha']
    except Exception:
        idx, file_sha = {'updated': '', 'items': []}, None

    items = idx.get('items') or []
    for f in files:
        name = os.path.basename(f)
        entry = {
            'tag': tag,
            'name': name,
            'size': os.path.getsize(f),
            'sha256': hashlib.sha256(open(f, 'rb').read()).hexdigest(),
            'url': 'https://github.com/%s/releases/download/%s/%s' % (repo, tag, name),
        }
        items = [i for i in items if i.get('name') != name] + [entry]
        print('index += %s  %s  %s' % (name, entry['size'], entry['sha256']))
    idx['items'] = items
    idx['updated'] = tag

    body = {'message': 'release-index: ' + tag,
            'content': base64.b64encode(json.dumps(idx, ensure_ascii=False, indent=2).encode()).decode()}
    if file_sha:
        body['sha'] = file_sha
    call('PUT', '%s/repos/%s/contents/release-index.json' % (API, repo), token, body)
    print('release-index.json 已更新，共 %d 条' % len(items))
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
