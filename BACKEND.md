# Visual Code Runner — Backend Implementation & Integration

**Status:** Backend implemented and integrated with the existing JavaFX frontend.
**Supersedes:** `BACKEND_HANDOFF.md` (the pre-implementation contract, kept for reference).

This document describes what the backend does, how it is wired into the UI, and the
conventions anyone extending it needs to know.

---

## 1. What changed

The frontend already defined the shared contracts (`model/*`, `WorkflowEngine`,
`MockWorkflowEngine`). None of those were replaced or duplicated. The backend was added
alongside them and the Run Workflow button was repointed at it.

### New backend files

| File | Purpose |
|---|---|
| `engine/RealWorkflowEngine.java` | The real engine. Implements `WorkflowEngine`; validates, orders, executes, snapshots. |
| `engine/HttpRequestExecutor.java` | Real HTTP calls via `java.net.http.HttpClient`. Methods, headers, body, timeouts, error translation. |
| `engine/HttpResponseData.java` | Immutable record of one HTTP exchange (status, headers, body, timing). |
| `engine/JsonPathExtractor.java` | Documented JSONPath subset, backed by Jackson. |
| `engine/VariableResolver.java` | `{name}` / `{{name}}` substitution with strict undefined-variable detection. |
| `engine/WorkflowValidator.java` | Graph and configuration validation + topological execution order. |
| `server/LocalApiServer.java` | Local test API on `com.sun.net.httpserver.HttpServer`. |

### Existing files modified

| File | Change |
|---|---|
| `ui/MainWindow.java` | Runs `RealWorkflowEngine` by default; pre-flight validation; Local API lifecycle; `cancel(true)`; timeline receives the full snapshot list; failure reporting. |
| `ui/Toolbar.java` | Engine selector (Real / Mock), Start/Stop Local API button, API status badge, live engine badge. |
| `ui/OutputPanel.java` | Added `showValidationErrors(List<String>)` for errors that occur before any step runs. |
| `Main.java` | Overrides `stop()` so the local API and any running execution shut down cleanly. |
| `model/ExecutionContext.java` | **Additive only.** Per-run fields for the latest HTTP exchange (`recordHttpExchange`, `getLastHttpStatus`, …), all `@JsonIgnore`. No existing method changed. |
| `model/WorkflowNode.java` | Default config for new nodes points at the local API; default extraction path is `$.userId`. |
| `util/WorkflowFactory.java` | The 5-step sample now targets `http://localhost:8080`, uses the demo credentials, and extracts `$.userId`. |

**`WorkflowEngine` was not changed.** `ExecutionResult execute(Workflow)` and the
`execute(Workflow, Consumer<ExecutionSnapshot>)` default method are exactly as the frontend
defined them. `MockWorkflowEngine` is untouched and still selectable as a demo mode.

---

## 2. Execution pipeline

```
Run Workflow (FX thread)
  │
  ├─ WorkflowValidator.validate(workflow)      ← pre-flight, errors shown immediately
  ├─ start Local Test API if the workflow targets localhost:8080 and it is not running
  │
  └─ javafx.concurrent.Task on a daemon thread
       └─ RealWorkflowEngine.execute(workflow, listener)
            ├─ WorkflowValidator.validateOrThrow(workflow)
            ├─ WorkflowValidator.determineExecutionOrder(workflow)   ← Kahn topological sort
            └─ for each node, in order:
                 ├─ REQUEST        → VariableResolver → HttpRequestExecutor → record in context
                 ├─ ASSERT_STATUS  → compare context.getLastHttpStatus() with expectedStatus
                 ├─ EXTRACT_JSON   → JsonPathExtractor → context.setVariable(name, value)
                 ├─ build an immutable ExecutionSnapshot
                 ├─ listener.accept(snapshot)   → Platform.runLater → timeline + output panel
                 └─ halt if the snapshot status is not SUCCESS
```

Every UI update from the background thread goes through `Platform.runLater`. No HTTP call
ever runs on the FX Application Thread.

### Snapshot statuses

| Status | Meaning |
|---|---|
| `SUCCESS` | The block did its job. For REQUEST this means the exchange completed — *any* HTTP status code, including 4xx/5xx. |
| `FAILED` | Assertion mismatch, extraction failure, undefined variable, transport error, bad configuration. |
| `CANCELLED` | The user pressed Stop before this block ran. |

`ExecutionSnapshot.isSuccess()` (frontend code) only treats `SUCCESS` as passing, which is
why these exact strings matter.

**Design decision:** a REQUEST block that receives HTTP 404 is `SUCCESS` — the request
itself worked. Deciding whether 404 is acceptable is the job of an Assert Status block. This
keeps the two concerns separate and matches how API test tools behave.

---

## 3. Variable substitution

Placeholders: `{name}` and `{{name}}` are equivalent. A name may contain letters, digits,
`_`, `.` and `-`.

Substitution is applied to the **URL, the headers and the body** of a REQUEST block.

A literal JSON body is safe: `{"username": "testuser"}` contains quotes and a colon, which
are not valid in a placeholder name, so it is left untouched. Only `{userId}`-shaped text is
replaced.

```java
// node config
url  = "http://localhost:8080/api/orders/{userId}"
body = "{\n  \"user\": {userId}\n}"

// context after an EXTRACT_JSON block: userId = 101
// sent
GET http://localhost:8080/api/orders/101
```

**Undefined variables are a hard error.** `VariableResolver.resolveStrict` throws a
`WorkflowException` naming every missing variable and listing what *is* defined, and the
request is never sent. Nothing is silently substituted with an empty string.

---

## 4. JSON extraction

`JsonPathExtractor.extract(json, path)` supports:

| Path | Meaning |
|---|---|
| `userId`, `$.userId` | top-level property |
| `$.data.userId` | nested property, any depth |
| `$.orders[0].orderId` | array element by index |
| `$[0].name` | root-level array |
| `orders.0.orderId` | dotted index form, equivalent to `orders[0]` |
| `$['userId']`, `$["userId"]` | bracket-quoted property name |
| `$` | the whole document |

Deliberately **not** supported, each rejected with a named error rather than a null:
wildcards (`$.orders[*]`), recursive descent (`$..id`), filter expressions
(`$.orders[?(@.id==1)]`), slices, functions.

Values are stored in the context as plain Java types: `Integer`, `Long`, `Double`,
`Boolean`, `String`. An object or array is stored as its compact JSON text.

Extraction fails loudly — with the path, what was found instead, and the available field
names — when the body is empty, is not JSON, the property is missing, an index is out of
bounds, or the value is `null`.

---

## 5. Validation rules

`WorkflowValidator.validate(workflow)` returns a list of readable problems (empty = runnable).
The UI shows them in a dialog and in the Errors tab, and execution does not start.

Checked:

- empty workflow; null blocks; blank or duplicate block ids; missing block type
- connections referencing non-existent blocks; self-connections; duplicate connections
- **branching** — more than one outgoing or incoming connection on any block
- **cycles** — detected before execution, so a workflow can never loop forever
- **disconnected chains** — more than one block with no incoming connection
- per-type configuration: REQUEST needs a URL and a supported method (`timeoutMs` must be a
  positive integer if set); ASSERT_STATUS needs a numeric status in 100–599; EXTRACT_JSON
  needs both a path and a variable name

**MVP limitation:** only a single directed path is executed. Branching and merging are
detected and refused with an explicit message rather than executed in an arbitrary order.
Execution order comes from the connection graph (Kahn topological sort), never from the
order nodes happen to sit in the canvas list.

---

## 6. Execution context and time travel

`ExecutionContext` holds, for one run only:

- `variables` — everything extracted so far
- the latest HTTP exchange: status, response body, request info, method, URL
- the current step number

A **new** `ExecutionContext` is constructed inside `execute()` on every call, so variables
can never leak from one run into the next (covered by a test).

After every block, a snapshot is built with the state **as it was at that moment**.
`ExecutionSnapshot` is `final`, its fields are `final`, and its variable map is wrapped in
`Collections.unmodifiableMap` over a defensive copy. `ExecutionResult` exposes an
unmodifiable snapshot list. Later execution cannot alter an earlier snapshot.

### The time-travel rule

Selecting a timeline step **only changes which saved snapshot is displayed**. It calls
`outputPanel.displaySnapshot(snapshot)` and highlights the node. It does not re-send a
request, re-run a block, recompute variables, or reverse anything. All of the history the UI
shows was captured at execution time and is read-only.

---

## 7. Local test API

`server/LocalApiServer.java`, built on `com.sun.net.httpserver.HttpServer`, default port
`8080`, bound to `localhost`, served by a daemon thread pool.

| Endpoint | Behaviour |
|---|---|
| `POST /api/login` | `{"username","password"}` → `200 {"token":"mock-token-123","userId":101,"message":"Login successful"}`; `401` on bad credentials; `400` on invalid JSON |
| `GET /api/users/{id}` | `200 {"userId","name","email"}`; `404` for an unknown id |
| `GET /api/orders/{userId}` | `200 {"userId","orders":[{"orderId","item","status"},…]}`; `404` for an unknown user |
| `GET /api/health` | `200 {"status":"UP","port":8080}` |

A wrong method on any endpoint returns `405`.

Demo credentials: `testuser` / `password123` (userId 101), `seconduser` / `password456`
(userId 102). This is fixed demo data; no production system is involved.

Lifecycle: `start()` is idempotent, so the port cannot be double-bound. An occupied port
raises an `IOException` whose message says so, and the UI surfaces it. `stop()` releases the
port. The toolbar button toggles it, `MainWindow` auto-starts it when the workflow targets
`localhost:8080`, and `Main.stop()` shuts it down when the window closes.

It can also run standalone:

```bash
mvn -q compile exec:java -Dexec.mainClass=com.visualcoder.server.LocalApiServer
# or: java -cp target/classes com.visualcoder.server.LocalApiServer 8080
```

---

## 8. Node configuration keys

The engine reads only these keys, exactly as the inspector writes them.

**REQUEST** — `name`, `method` (`GET`/`POST`/`PUT`/`DELETE`), `url`, `headers`
(`Key: Value` per line; `#` comments and blank lines ignored), `body`,
`timeoutMs` (optional, default 15000).

**ASSERT_STATUS** — `name`, `expectedStatus`, `description` (optional, appended to the message).

**EXTRACT_JSON** — `name`, `jsonPath`, `variableName`, `description` (optional).

Nothing is hardcoded in the engine; every value comes from the node.

---

## 9. Error handling

Each case below produces a readable message in the Errors tab, the console, or a dialog:

invalid or relative URL · unsupported scheme · unsupported HTTP method · invalid header ·
empty URL · connection refused · unknown host · request timeout · I/O error · invalid JSON ·
failed assertion · assertion with no preceding request · missing JSON property · index out of
bounds · explicit null value · unsupported JSONPath syntax · undefined variable · missing
configuration · invalid workflow graph · cycle · branching · disconnected blocks ·
local API port in use · unexpected runtime error.

Transport and extraction failures become `FAILED` snapshots, so they are inspectable on the
timeline like any other step. Validation failures happen before execution, so they are
reported through `OutputPanel.showValidationErrors` instead.

---

## 10. Tests

`mvn test` — **63 tests, all passing.**

| Test class | Covers |
|---|---|
| `HttpRequestExecutorTest` (7) | real GET/POST, non-2xx passthrough, malformed/relative/non-http URLs, unsupported method, connection refused, header parsing |
| `JsonPathExtractorTest` (10) | simple/nested/array/root-array/quoted paths, missing property, out-of-bounds index, invalid JSON, null value, unsupported syntax, container values |
| `VariableResolverTest` (8) | URL/header/body substitution, literal JSON safety, undefined variables, lenient mode, placeholder discovery |
| `WorkflowValidatorTest` (9) | sample validity, order from connections, empty workflow, invalid connection, cycles, branching, disconnected blocks, per-type config, duplicate ids |
| `RealWorkflowEngineTest` (14) | full 5-step run, step listener, invalid login, missing user, wrong expected status, bad extraction path, undefined variable, orphan assert/extract, connection failure, validation throwing, historical variable state, immutability, per-run isolation, connection-graph ordering |
| `SampleWorkflowIntegrationTest` (1) | the **shipped** sample workflow executed by the real engine against the local API on port 8080 — the automated equivalent of pressing Run Workflow |
| `LocalApiServerTest` (7) | all endpoints, 401, 404, 405, port-in-use, lifecycle |
| `MockWorkflowEngineTest`, `WorkflowTest` (7) | pre-existing frontend tests, still passing |

---

## 11. Extending the backend

- **A new block type:** add it to `BlockType`, add a branch in
  `RealWorkflowEngine.executeNode` (the `switch` is exhaustive, so the compiler will point at
  it), add its config rules to `WorkflowValidator.validateNodeConfig`, and add an inspector
  form in `InspectorPanel`.
- **Branching:** replace `determineExecutionOrder` with a traversal that handles multiple
  successors, and remove the branching checks from `validate`.
- **Response assertions beyond status** (body matching, header checks): follow the
  `ASSERT_STATUS` shape — read config, compare against `ExecutionContext`, build a snapshot
  with a precise message and `error`.
- Keep snapshots immutable and keep building them through `ExecutionSnapshot.builder()`.
