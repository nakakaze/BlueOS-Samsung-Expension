#!/usr/bin/env python3
# Part of BlueOS by m89wppy: https://github.com/m89wppy/BlueOS
"""Finishes the projects `repo sync` could not download over a connection that keeps dropping (build.sh runs this).

git downloads a project as one stream: when the connection drops, all of it is lost. And `repo` leaves out --depth=1
once the first try of a project has failed, so every new try asks for its whole history. This downloads such projects
without history and in pieces: first the list of files, then the files, a few hundred or thousand at a time. Finished
pieces stay on the disk, also when this is stopped. Afterwards `repo sync` finds the projects complete.

usage: fetch-big.py [--list] <top of the source tree>
"""
import collections
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

FIRST, MOST = 200, 10000   # files in a piece
FAST, SLOW = 20, 60        # seconds: a faster piece makes the next one bigger, a slower one smaller
GIVE_UP = 25               # failures in a row without a single finished piece
TMP_REF = 'refs/blueos/fetch-big'
GIT = ['git', '-c', 'http.version=HTTP/1.1', '-c', 'http.lowSpeedLimit=1000', '-c', 'http.lowSpeedTime=60',
       '-c', 'gc.auto=0', '-c', 'maintenance.auto=false', '-c', 'fetch.negotiationAlgorithm=noop']
ENV = dict(os.environ, GIT_TERMINAL_PROMPT='0', GIT_NO_LAZY_FETCH='1')


class Project:
    def __init__(self, top, path, name, remote, revision):
        self.path, self.name, self.remote, self.revision = path, name, remote, revision
        self.gitdir = os.path.join(top, '.repo/projects', path + '.git')
        if re.fullmatch('[0-9a-f]{40}', revision):
            self.source, self.local = revision, revision
        elif revision.startswith('refs/tags/'):
            self.source = self.local = revision
        else:
            branch = revision.removeprefix('refs/heads/')
            self.source, self.local = 'refs/heads/' + branch, f'refs/remotes/{remote}/{branch}'

    def git(self, *args, **kw):
        return subprocess.run(GIT + ['--git-dir', self.gitdir, *args], env=ENV, text=True, **kw)

    def out(self, *args):
        r = self.git(*args, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        return r.stdout.strip() if r.returncode == 0 else ''

    def has(self, rev):
        return bool(self.out('rev-parse', '-q', '--verify', rev + '^{tree}'))


def projects(top):
    r = subprocess.run(['repo', 'manifest'], cwd=top, stdout=subprocess.PIPE, text=True)
    if r.returncode:
        sys.exit('fetch-big: `repo manifest` failed')
    root = ET.fromstring(r.stdout)
    default = root.find('default')
    default = default.attrib if default is not None else {}
    remotes = {x.get('name'): x.get('revision') for x in root.findall('remote')}
    for x in root.findall('project'):
        remote = x.get('remote') or default.get('remote')
        revision = x.get('revision') or remotes.get(remote) or default.get('revision')
        yield Project(top, x.get('path') or x.get('name'), x.get('name'), remote, revision)


def unfinished(top):
    # Started (the folder is there), but its revision isn't: what was never started is left to `repo sync`
    for p in projects(top):
        if os.path.isdir(p.gitdir) and (not p.has(p.local) or p.out('rev-parse', '-q', '--verify', TMP_REF)):
            yield p


class Tries:
    """Waits longer after every failure in a row; False = give up."""
    def __init__(self):
        self.failed = 0

    def again(self, error):
        self.failed += 1
        if self.failed >= GIVE_UP:
            return False
        wait = min(2 * self.failed, 60)
        reason = next((l for l in error.splitlines() if re.match('(error|fatal):', l)), 'no reason given')
        print(f'    dropped ({reason[:110]}); again in {wait} s', flush=True)
        time.sleep(wait)
        return True


def fetch(p):
    url = p.out('config', f'remote.{p.remote}.url')
    if not url:
        print(f'    no address for the remote {p.remote}')
        return False
    # What a killed git left behind: useless, and gigabytes for these projects
    pack = os.path.join(p.gitdir, 'objects/pack')
    for f in os.listdir(pack) if os.path.isdir(pack) else []:
        if f.startswith('tmp_'):
            os.remove(os.path.join(pack, f))

    common = ['--quiet', '--no-tags', '--no-write-fetch-head', '--recurse-submodules=no', '--filter=blob:none']
    tries = Tries()
    while not p.has(TMP_REF):
        r = p.git('fetch', *common, '--depth=1', url, f'+{p.source}:{TMP_REF}', stderr=subprocess.PIPE)
        if r.returncode and not tries.again(r.stderr):
            return False

    listing = p.git('rev-list', '--objects', '--missing=print', TMP_REF, stdout=subprocess.PIPE)
    if listing.returncode:
        return False
    missing = [l[1:] for l in listing.stdout.splitlines() if l.startswith('?')]
    total, size, most, tries, shown = len(missing), FIRST, MOST, Tries(), 0
    # Pieces that failed, cut in halves: they wait until the rest is there, so a huge file ends up alone, at the end
    later = collections.deque()
    print(f'    {total} files to download', flush=True)
    while missing or later:
        if missing:
            piece, missing = missing[:size], missing[size:]
        else:
            piece = later.popleft()
        start = time.time()
        r = p.git('fetch', *common, '--stdin', url, input='\n'.join(piece) + '\n', stderr=subprocess.PIPE)
        took = time.time() - start
        if r.returncode:
            half = (len(piece) + 1) // 2
            later.extend(x for x in (piece[:half], piece[half:]) if x)
            # This was too much for the connection: stay below it, and come back up only slowly
            most = max(FIRST // 10, size * 2 // 3)
            size = max(FIRST // 10, size // 2)
            if not tries.again(r.stderr):
                return False
            continue
        tries.failed = 0
        most = min(MOST, most + most // 20 + 1)
        if took < FAST:
            size = min(most, size * 2)
        elif took > SLOW:
            size = max(FIRST // 10, size // 2)
        left = len(missing) + sum(map(len, later))
        if time.time() - shown > 10 or not left:
            shown = time.time()
            print(f'    {100 * (total - left) // total}% ({left} files left)', flush=True)

    # Only a complete project gets the name `repo` looks for
    check = p.git('rev-list', '--objects', '--missing=print', TMP_REF, stdout=subprocess.PIPE)
    if check.returncode or any(l.startswith('?') for l in check.stdout.splitlines()):
        print('    still incomplete')
        return False
    if p.local != p.source or not re.fullmatch('[0-9a-f]{40}', p.source):
        if p.git('update-ref', p.local, TMP_REF).returncode:
            return False
    # The marks of a partial download are not needed any more: nothing is missing
    for f in os.listdir(pack):
        if f.endswith('.promisor'):
            os.remove(os.path.join(pack, f))
    for key in ('promisor', 'partialclonefilter'):
        for section in (url, p.remote):
            p.git('config', '--unset-all', f'remote.{section}.{key}')
    # Without the temporary name a pinned commit has no name at all, like after `repo sync`
    return p.git('update-ref', '-d', TMP_REF).returncode == 0


def main():
    args = [a for a in sys.argv[1:] if a != '--list']
    if len(args) != 1:
        sys.exit(__doc__)
    if '--list' not in sys.argv:
        print('Looking for projects whose download was cut off (can take a few minutes on a hard disk)', flush=True)
    todo = list(unfinished(os.path.abspath(args[0])))
    if '--list' in sys.argv:
        print('\n'.join(p.path for p in todo))
        return
    failed = []
    for i, p in enumerate(todo, 1):
        print(f'[{i}/{len(todo)}] {p.path}', flush=True)
        if not fetch(p):
            failed.append(p.path)
    if failed:
        sys.exit('fetch-big: not finished: ' + ', '.join(failed))


if __name__ == '__main__':
    try:
        main()
    except KeyboardInterrupt:
        sys.exit('\nstopped: finished pieces are kept')
