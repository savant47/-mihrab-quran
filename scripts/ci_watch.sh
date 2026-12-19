#!/usr/bin/env bash
set -euo pipefail

# Automated GitHub Actions CI watcher for Termux & CI-less environments.
# Usage: bash scripts/ci_watch.sh [optional_commit_sha]
#
# Environment overrides:
#   CI_TIMEOUT_SECONDS       (default: 300)
#   CI_POLL_INTERVAL_SECONDS (default: 10)

TIMEOUT_SECONDS="${CI_TIMEOUT_SECONDS:-300}"
POLL_INTERVAL_SECONDS="${CI_POLL_INTERVAL_SECONDS:-10}"

if [ -t 1 ]; then
  GREEN='\033[0;32m'
  RED='\033[0;31m'
  YELLOW='\033[1;33m'
  CYAN='\033[0;36m'
  RESET='\033[0m'
else
  GREEN=''
  RED=''
  YELLOW=''
  CYAN=''
  RESET=''
fi

# 1. Resolve target commit SHA
TARGET_SHA="${1:-$(git rev-parse HEAD)}"
if [ -z "$TARGET_SHA" ]; then
  echo -e "${RED}CI_ERROR: Could not determine target commit SHA.${RESET}" >&2
  exit 1
fi
SHORT_SHA="${TARGET_SHA:0:7}"

# 2. Resolve owner/repo dynamically from origin URL (HTTPS or SSH)
REMOTE_URL="$(git remote get-url origin 2>/dev/null || true)"
if [ -z "$REMOTE_URL" ]; then
  echo -e "${RED}CI_ERROR: Could not read git remote 'origin' URL.${RESET}" >&2
  exit 1
fi

REPO_SLUG="$(printf '%s\n' "$REMOTE_URL" | sed -E 's#^ssh://git@github\.com/##; s#^git@github\.com:##; s#^https://([^@]+@)?github\.com/##; s#\.git$##; s#/*$##')"
if ! printf '%s\n' "$REPO_SLUG" | grep -qE '^[^/]+/[^/]+$'; then
  echo -e "${RED}CI_ERROR: Could not parse GitHub owner/repo from origin URL: ${REMOTE_URL}${RESET}" >&2
  exit 1
fi

# 3. Read GitHub token dynamically from git credential fill (never hardcoded or printed)
GH_TOKEN="$(printf "protocol=https\nhost=github.com\n\n" | git credential fill 2>/dev/null | awk -F= '/^password=/{sub(/^password=/,""); print; exit}')"
if [ -z "$GH_TOKEN" ]; then
  echo -e "${RED}CI_ERROR: No GitHub credentials found via 'git credential fill'.${RESET}" >&2
  exit 1
fi

AUTH_HEADER="Authorization: Bearer ${GH_TOKEN}"
ACCEPT_HEADER="Accept: application/vnd.github+json"

api_get() {
  local url="$1"
  curl -sS -H "$AUTH_HEADER" -H "$ACCEPT_HEADER" -H "X-GitHub-Api-Version: 2022-11-28" "$url"
}

# Extract top-level fields from the first object inside "workflow_runs": [...]
parse_latest_run_json() {
  awk '
  BEGIN {
    in_runs = 0
    arr_depth = 0
    obj_depth = 0
    got_first_obj = 0
    key = ""
  }
  {
    n = length($0)
    i = 1
    while (i <= n) {
      ch = substr($0, i, 1)
      if (in_str) {
        if (esc) { cur = cur ch; esc = 0 }
        else if (ch == "\\") { esc = 1 }
        else if (ch == "\"") {
          in_str = 0
          if (want_key) { key = cur; want_key = 0; waiting_val = 1 }
          else if (in_runs && obj_depth == 1 && waiting_val) {
            if (key == "status") status = cur
            else if (key == "conclusion") conclusion = cur
            else if (key == "html_url") html_url = cur
            else if (key == "name") name = cur
            else if (key == "created_at") created_at = cur
            waiting_val = 0
          }
          cur = ""
        } else { cur = cur ch }
      } else {
        if (ch == "\"") {
          in_str = 1; cur = ""
          if (!waiting_val) want_key = 1
        } else if (ch == ":") {
          # colon separates key and value
        } else if (ch == ",") {
          waiting_val = 0; want_key = 0; key = ""
        } else if (ch == "[") {
          if (key == "workflow_runs" && !in_runs) {
            in_runs = 1; arr_depth = 1
          } else if (in_runs) { arr_depth++ }
          waiting_val = 0; want_key = 0; key = ""
        } else if (ch == "]") {
          if (in_runs) {
            arr_depth--
            if (arr_depth == 0) in_runs = 0
          }
          waiting_val = 0; want_key = 0; key = ""
        } else if (ch == "{") {
          if (in_runs && arr_depth == 1) {
            obj_depth++
            if (obj_depth == 1 && !got_first_obj) { got_first_obj = 1 }
          } else if (in_runs) {
            obj_depth++
          }
          waiting_val = 0; want_key = 0; key = ""
        } else if (ch == "}") {
          if (in_runs) {
            obj_depth--
            if (obj_depth == 0 && got_first_obj) {
              printf "%s\t%s\t%s\t%s\t%s\t%s\t%s\n", run_id, run_number, status, conclusion, html_url, name, created_at
              exit 0
            }
          }
          waiting_val = 0; want_key = 0; key = ""
        } else if (in_runs && obj_depth == 1 && waiting_val && ch ~ /[0-9n]/) {
          tok = ""
          while (i <= n && substr($0, i, 1) ~ /[0-9a-zA-Z_-]/) {
            tok = tok substr($0, i, 1); i++
          }
          i--
          if (key == "id" && run_id == "") run_id = tok
          else if (key == "run_number" && run_number == "") run_number = tok
          else if (key == "conclusion" && conclusion == "") conclusion = tok
          waiting_val = 0
        }
      }
      i++
    }
  }'
}

# Extract failed job IDs and names (one per line: id<TAB>name)
parse_failed_jobs() {
  awk '
  BEGIN { in_jobs = 0; arr_depth = 0; obj_depth = 0 }
  {
    n = length($0)
    i = 1
    while (i <= n) {
      ch = substr($0, i, 1)
      if (in_str) {
        if (esc) { cur = cur ch; esc = 0 }
        else if (ch == "\\") { esc = 1 }
        else if (ch == "\"") {
          in_str = 0
          if (want_key) { key = cur; want_key = 0; waiting_val = 1 }
          else if (in_jobs && obj_depth == 1 && waiting_val) {
            if (key == "conclusion") conclusion = cur
            else if (key == "name") name = cur
            waiting_val = 0
          }
          cur = ""
        } else { cur = cur ch }
      } else {
        if (ch == "\"") {
          in_str = 1; cur = ""
          if (!waiting_val) want_key = 1
        } else if (ch == ",") {
          waiting_val = 0; want_key = 0; key = ""
        } else if (ch == "[") {
          if (key == "jobs" && !in_jobs) { in_jobs = 1; arr_depth = 1 }
          else if (in_jobs) { arr_depth++ }
          waiting_val = 0; want_key = 0; key = ""
        } else if (ch == "]") {
          if (in_jobs) { arr_depth--; if (arr_depth == 0) in_jobs = 0 }
          waiting_val = 0; want_key = 0; key = ""
        } else if (ch == "{") {
          if (in_jobs) {
            obj_depth++
            if (obj_depth == 1) { job_id = ""; conclusion = ""; name = "" }
          }
          waiting_val = 0; want_key = 0; key = ""
        } else if (ch == "}") {
          if (in_jobs) {
            if (obj_depth == 1 && conclusion == "failure" && job_id != "") {
              printf "%s\t%s\n", job_id, name
            }
            obj_depth--
          }
          waiting_val = 0; want_key = 0; key = ""
        } else if (in_jobs && obj_depth == 1 && waiting_val && ch ~ /[0-9n]/) {
          tok = ""
          while (i <= n && substr($0, i, 1) ~ /[0-9a-zA-Z_-]/) {
            tok = tok substr($0, i, 1); i++
          }
          i--
          if (key == "id" && job_id == "") job_id = tok
          else if (key == "conclusion") conclusion = tok
          waiting_val = 0
        }
      }
      i++
    }
  }'
}

find_release_tag_for_sha() {
  local releases_json
  releases_json="$(api_get "https://api.github.com/repos/${REPO_SLUG}/releases?per_page=10" || true)"
  if [ -z "$releases_json" ]; then
    return 0
  fi
  printf '%s\n' "$releases_json" | awk -v sha="$TARGET_SHA" '
  BEGIN { obj_depth = 0 }
  {
    n = length($0); i = 1
    while (i <= n) {
      ch = substr($0, i, 1)
      if (in_str) {
        if (esc) { cur = cur ch; esc = 0 }
        else if (ch == "\\") { esc = 1 }
        else if (ch == "\"") {
          in_str = 0
          if (want_key) { key = cur; want_key = 0; waiting_val = 1 }
          else if (obj_depth == 1 && waiting_val) {
            if (key == "tag_name") tag_name = cur
            else if (key == "target_commitish") target_commitish = cur
            else if (key == "html_url") html_url = cur
            else if (key == "body") body = cur
            waiting_val = 0
          }
          cur = ""
        } else { cur = cur ch }
      } else {
        if (ch == "\"") { in_str = 1; cur = ""; if (!waiting_val) want_key = 1 }
        else if (ch == ",") { waiting_val = 0; want_key = 0; key = "" }
        else if (ch == "[" || ch == "]") { waiting_val = 0; want_key = 0; key = "" }
        else if (ch == "{") { obj_depth++; if (obj_depth == 1) { tag_name = ""; target_commitish = ""; html_url = ""; body = "" }; waiting_val = 0; want_key = 0; key = "" }
        else if (ch == "}") {
          if (obj_depth == 1 && tag_name != "") {
            if (target_commitish == sha || index(body, substr(sha, 1, 7)) > 0) {
              printf "%s\t%s\n", tag_name, html_url
              exit 0
            }
          }
          obj_depth--
          waiting_val = 0; want_key = 0; key = ""
        }
      }
      i++
    }
  }'
}

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

echo -e "${CYAN}Watching GitHub Actions for ${REPO_SLUG} @ ${SHORT_SHA} (timeout ${TIMEOUT_SECONDS}s)...${RESET}"

ELAPSED=0
RUN_ID=""
RUN_NUMBER=""
STATUS=""
CONCLUSION=""
RUN_URL=""
RUN_NAME=""

while [ "$ELAPSED" -le "$TIMEOUT_SECONDS" ]; do
  RUNS_JSON="$(api_get "https://api.github.com/repos/${REPO_SLUG}/actions/runs?head_sha=${TARGET_SHA}&per_page=10" || true)"
  RUN_ROW="$(printf '%s\n' "$RUNS_JSON" | parse_latest_run_json || true)"

  if [ -n "$RUN_ROW" ]; then
    IFS=$'\t' read -r RUN_ID RUN_NUMBER STATUS CONCLUSION RUN_URL RUN_NAME _CREATED_AT <<< "$RUN_ROW"
    echo "[${ELAPSED}s] Run #${RUN_NUMBER} (${RUN_NAME}): status=${STATUS}, conclusion=${CONCLUSION:-pending}"
    if [ "$STATUS" = "completed" ]; then
      break
    fi
  else
    echo "[${ELAPSED}s] Waiting for workflow run to appear for ${SHORT_SHA}..."
  fi

  if [ "$ELAPSED" -ge "$TIMEOUT_SECONDS" ]; then
    echo -e "${RED}CI_TIMEOUT: Timed out after ${TIMEOUT_SECONDS}s waiting for ${REPO_SLUG} @ ${SHORT_SHA}.${RESET}" >&2
    if [ -n "$RUN_URL" ]; then
      echo "Workflow Run URL: $RUN_URL" >&2
    fi
    exit 1
  fi

  sleep "$POLL_INTERVAL_SECONDS"
  ELAPSED=$((ELAPSED + POLL_INTERVAL_SECONDS))
done

if [ "$CONCLUSION" = "success" ]; then
  REL_ROW="$(find_release_tag_for_sha || true)"
  echo ""
  echo -e "${GREEN}CI_SUCCESS${RESET}"
  echo -e "${GREEN}Repository: ${REPO_SLUG}${RESET}"
  echo -e "${GREEN}Commit:     ${SHORT_SHA} (${TARGET_SHA})${RESET}"
  echo -e "${GREEN}Run:        #${RUN_NUMBER} (id=${RUN_ID})${RESET}"
  echo -e "${GREEN}URL:        ${RUN_URL}${RESET}"
  if [ -n "$REL_ROW" ]; then
    IFS=$'\t' read -r REL_TAG REL_URL <<< "$REL_ROW"
    echo -e "${GREEN}Release:    ${REL_TAG} (${REL_URL})${RESET}"
  fi
  exit 0
fi

# Failure path: fetch failed job logs and extract compiler/Gradle error lines
echo ""
echo -e "${RED}CI_FAILURE: Run #${RUN_NUMBER} finished with conclusion='${CONCLUSION}'.${RESET}" >&2
echo -e "${RED}URL: ${RUN_URL}${RESET}" >&2

JOBS_JSON="$(api_get "https://api.github.com/repos/${REPO_SLUG}/actions/runs/${RUN_ID}/jobs?per_page=30" || true)"
FAILED_JOBS="$(printf '%s\n' "$JOBS_JSON" | parse_failed_jobs || true)"

if [ -z "$FAILED_JOBS" ]; then
  echo -e "${YELLOW}No individual failed job found in API response. Check URL above.${RESET}" >&2
  exit 1
fi

FOUND_ERRORS=0
while IFS=$'\t' read -r JOB_ID JOB_NAME; do
  [ -z "$JOB_ID" ] && continue
  LOG_FILE="${TMP_DIR}/job_${JOB_ID}.log"
  echo ""
  echo -e "${RED}=== Failed Job: ${JOB_NAME} (id=${JOB_ID}) ===${RESET}" >&2
  curl -sSL -H "$AUTH_HEADER" -H "$ACCEPT_HEADER" -H "X-GitHub-Api-Version: 2022-11-28" \
    "https://api.github.com/repos/${REPO_SLUG}/actions/jobs/${JOB_ID}/logs" -o "$LOG_FILE" || true

  if [ -s "$LOG_FILE" ]; then
    EXTRACTED="$(awk '
      /e: file:\/\/\// { print; next_cnt = 6; next }
      /FAILURE:/ { print; next_cnt = 3; next }
      /\* What went wrong:/ { print; next_cnt = 6; next }
      /> Task .* FAILED/ { print; next_cnt = 0; next }
      /CompilationErrorException/ { print; next_cnt = 0; next }
      next_cnt > 0 { print; next_cnt-- }
    ' "$LOG_FILE")"
    if [ -n "$EXTRACTED" ]; then
      FOUND_ERRORS=1
      printf '%s\n' "$EXTRACTED" >&2
    else
      echo "(No standard Kotlin/Gradle error markers matched; tailing last 40 log lines:)" >&2
      tail -n 40 "$LOG_FILE" >&2
    fi
  else
    echo "(Could not download job log or log was empty.)" >&2
  fi
done <<< "$FAILED_JOBS"

if [ "$FOUND_ERRORS" -eq 0 ]; then
  echo -e "${YELLOW}Review the workflow log URL above for full details.${RESET}" >&2
fi

exit 1
