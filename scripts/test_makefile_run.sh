#!/usr/bin/env bash
set -euo pipefail

# Test suite for root Makefile `run` target caffeinate integration (Issue #22).
# Uses isolated temporary PATH directories with stub binaries to verify behavior
# without launching full backend/frontend/database processes.

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

PASS_COUNT=0
FAIL_COUNT=0

assert_eq() {
  local expected="$1"
  local actual="$2"
  local label="$3"
  if [[ "$expected" == "$actual" ]]; then
    echo "PASS: $label"
    PASS_COUNT=$((PASS_COUNT + 1))
  else
    echo "FAIL: $label (expected '$expected', got '$actual')"
    FAIL_COUNT=$((FAIL_COUNT + 1))
  fi
}

assert_contains() {
  local haystack="$1"
  local needle="$2"
  local label="$3"
  if [[ "$haystack" == *"$needle"* ]]; then
    echo "PASS: $label"
    PASS_COUNT=$((PASS_COUNT + 1))
  else
    echo "FAIL: $label (expected output to contain '$needle', got '$haystack')"
    FAIL_COUNT=$((FAIL_COUNT + 1))
  fi
}

assert_not_contains() {
  local haystack="$1"
  local needle="$2"
  local label="$3"
  if [[ "$haystack" != *"$needle"* ]]; then
    echo "PASS: $label"
    PASS_COUNT=$((PASS_COUNT + 1))
  else
    echo "FAIL: $label (expected output NOT to contain '$needle')"
    FAIL_COUNT=$((FAIL_COUNT + 1))
  fi
}

# Helper: create minimal POSIX tool symlinks so `make` and shell builtins work
# in an isolated PATH without leaking host `mprocs` or `caffeinate`.
setup_base_bin() {
  local dir="$1"
  mkdir -p "$dir"
  for tool in sh bash sed env echo printf rm mkdir cat; do
    local found
    found="$(command -v "$tool" || true)"
    if [[ -n "$found" ]]; then
      ln -sf "$found" "$dir/$tool"
    fi
  done
}

# 1. Negative scenario: mprocs missing -> exit 1 with install instructions
BIN_NO_MPROCS="$TMP_DIR/bin_no_mprocs"
setup_base_bin "$BIN_NO_MPROCS"
set +e
OUT_NO_MPROCS="$(cd "$REPO_ROOT" && PATH="$BIN_NO_MPROCS" /usr/bin/make run 2>&1)"
RC_NO_MPROCS=$?
set -e
assert_eq "2" "$RC_NO_MPROCS" "Missing mprocs exits with non-zero make status (2)"
assert_contains "$OUT_NO_MPROCS" "mprocs is not installed. Run: brew install mprocs" "Missing mprocs prints install instructions"

# 2. Happy path (macOS): mprocs and caffeinate present -> runs caffeinate -is mprocs --config mprocs.json
BIN_MACOS="$TMP_DIR/bin_macos"
setup_base_bin "$BIN_MACOS"
cat > "$BIN_MACOS/mprocs" <<'EOF'
#!/usr/bin/env bash
echo "STUB_MPROCS args: $*"
EOF
cat > "$BIN_MACOS/caffeinate" <<'EOF'
#!/usr/bin/env bash
echo "STUB_CAFFEINATE args: $*"
EOF
chmod +x "$BIN_MACOS/mprocs" "$BIN_MACOS/caffeinate"

OUT_MACOS="$(cd "$REPO_ROOT" && PATH="$BIN_MACOS" /usr/bin/make run 2>&1)"
assert_contains "$OUT_MACOS" "STUB_CAFFEINATE args: -is mprocs --config mprocs.json" "macOS make run invokes caffeinate -is mprocs --config mprocs.json"

# Also verify default `make` target (`all: run`)
OUT_DEFAULT="$(cd "$REPO_ROOT" && PATH="$BIN_MACOS" /usr/bin/make 2>&1)"
assert_contains "$OUT_DEFAULT" "STUB_CAFFEINATE args: -is mprocs --config mprocs.json" "Default make target invokes caffeinate -is mprocs --config mprocs.json"

# 3. Edge case (non-macOS): mprocs present, caffeinate absent -> notice + direct mprocs
BIN_LINUX="$TMP_DIR/bin_linux"
setup_base_bin "$BIN_LINUX"
cp "$BIN_MACOS/mprocs" "$BIN_LINUX/mprocs"
chmod +x "$BIN_LINUX/mprocs"

OUT_LINUX="$(cd "$REPO_ROOT" && PATH="$BIN_LINUX" /usr/bin/make run 2>&1)"
assert_contains "$OUT_LINUX" "caffeinate not found" "Non-macOS make run prints notice when caffeinate is absent"
assert_contains "$OUT_LINUX" "STUB_MPROCS args: --config mprocs.json" "Non-macOS make run starts mprocs --config mprocs.json directly"

# 4. Edge case: standalone targets do not invoke caffeinate
DRY_BACKEND="$(cd "$REPO_ROOT" && /usr/bin/make -n run_backend 2>&1)"
DRY_FRONTEND="$(cd "$REPO_ROOT" && /usr/bin/make -n run_frontend 2>&1)"
assert_not_contains "$DRY_BACKEND" "caffeinate" "make run_backend does not invoke caffeinate"
assert_not_contains "$DRY_FRONTEND" "caffeinate" "make run_frontend does not invoke caffeinate"

# 5. Real macOS caffeinate assertion test (if /usr/bin/caffeinate and pmset exist)
if [[ -x /usr/bin/caffeinate && -x /usr/bin/pmset ]]; then
  /usr/bin/caffeinate -is /bin/sleep 2 &
  CAFF_PID=$!
  sleep 0.5
  ASSERTIONS="$(/usr/bin/pmset -g assertions 2>&1 || true)"
  assert_contains "$ASSERTIONS" "PreventUserIdleSystemSleep" "Real caffeinate -is creates PreventUserIdleSystemSleep assertion"
  assert_contains "$ASSERTIONS" "PreventSystemSleep" "Real caffeinate -is creates PreventSystemSleep assertion"
  assert_not_contains "$ASSERTIONS" "pid $CAFF_PID(sleep): [0x0000000000000000] 00:00:00 PreventUserIdleDisplaySleep" "Real caffeinate -is does not prevent display sleep"
  wait "$CAFF_PID" || true
fi

echo ""
echo "Summary: $PASS_COUNT passed, $FAIL_COUNT failed"
if [[ "$FAIL_COUNT" -ne 0 ]]; then
  exit 1
fi
