"""Runs a user's Python file inside the app and returns everything it printed."""
import io
import os
import runpy
import sys
import traceback


def run(path, cwd):
    old = (sys.stdout, sys.stderr, sys.stdin, list(sys.argv), os.getcwd())
    buf = io.StringIO()
    folder = os.path.dirname(path)
    sys.stdout = sys.stderr = buf
    sys.stdin = io.StringIO("")
    sys.argv = [path]
    sys.path.insert(0, folder)
    try:
        os.chdir(cwd)
        runpy.run_path(path, run_name="__main__")
    except SystemExit as e:
        if e.code not in (None, 0) and not isinstance(e.code, int):
            print(e.code)
    except BaseException:
        traceback.print_exc()
    finally:
        try:
            sys.stdout.flush()
        except Exception:
            pass
        sys.stdout, sys.stderr, sys.stdin, sys.argv = old[0], old[1], old[2], old[3]
        try:
            os.chdir(old[4])
        except Exception:
            pass
        if folder in sys.path:
            sys.path.remove(folder)
    return buf.getvalue()


# ---------------------------------------------------------------
#  Scripts that start their own web page (http.server, Flask...)
# ---------------------------------------------------------------
import threading
import time

_servers = []
_state = {"thread": None, "buf": None, "old": None}


class _Out(io.StringIO):
    def write(self, s):
        try:
            return io.StringIO.write(self, s)
        except Exception:
            return 0


def _patch():
    import socketserver
    if getattr(socketserver.BaseServer, "_tm3u", False):
        return
    orig = socketserver.BaseServer.__init__

    def init(self, *a, **k):
        orig(self, *a, **k)
        _servers.append(self)

    socketserver.BaseServer.__init__ = init
    socketserver.BaseServer._tm3u = True

    # Serve several requests at once, so one slow request never freezes the whole page.
    # Methods are copied onto TCPServer itself (no class swap), so http.server and
    # ThreadingHTTPServer keep working however the script imports them.
    try:
        tm = socketserver.ThreadingMixIn
        tcp = socketserver.TCPServer
        tcp.process_request = tm.process_request
        tcp.process_request_thread = tm.process_request_thread
        tcp.daemon_threads = True
        tcp.block_on_close = False
        tcp._threads = socketserver._NoThreads()
        tcp.allow_reuse_address = True
    except Exception:
        pass


def serve(path, cwd):
    """Starts the script in the background and returns at once."""
    stop()
    _patch()
    buf = _Out()
    _state["buf"] = buf
    _state["old"] = (sys.stdout, sys.stderr)
    sys.stdout = sys.stderr = buf
    folder = os.path.dirname(path)

    def body():
        sys.argv = [path]
        if folder not in sys.path:
            sys.path.insert(0, folder)
        try:
            os.chdir(cwd)
            runpy.run_path(path, run_name="__main__")
        except SystemExit:
            pass
        except BaseException:
            traceback.print_exc(file=buf)

    t = threading.Thread(target=body, daemon=True)
    _state["thread"] = t
    t.start()
    return True


def wait_url(timeout):
    """Waits until the script opens its web page; returns its address or '' if it stopped."""
    end = time.time() + float(timeout)
    while time.time() < end:
        for s in list(_servers):
            try:
                fd = s.socket.fileno()
                if fd < 0:
                    continue
                host, port = s.server_address[0], s.server_address[1]
                if not port:
                    continue
                if host in ("", "0.0.0.0", "::"):
                    host = "127.0.0.1"
                return "http://%s:%d/" % (host, port)
            except Exception:
                pass
        t = _state["thread"]
        if t is None or not t.is_alive():
            return ""
        time.sleep(0.2)
    return ""


def output():
    b = _state["buf"]
    return b.getvalue() if b is not None else ""


def running():
    t = _state["thread"]
    return bool(t is not None and t.is_alive())


def stop():
    for s in list(_servers):
        try:
            th = threading.Thread(target=s.shutdown, daemon=True)
            th.start()
            th.join(3)
        except Exception:
            pass
        try:
            s.server_close()
        except Exception:
            pass
    del _servers[:]
    t = _state["thread"]
    if t is not None:
        t.join(3)
    _state["thread"] = None
    if _state["old"] is not None:
        sys.stdout, sys.stderr = _state["old"]
        _state["old"] = None
    return True
