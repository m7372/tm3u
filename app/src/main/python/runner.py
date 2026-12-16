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
