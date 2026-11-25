# Visual Code Runner - Report Notes

Source of truth: the code in `src/` and `pom.xml`; `README.md` is kept in sync with it.

---

## 1. Technologies and Versions (from `pom.xml`)

| Item | Version / artifact | Purpose |
|---|---|---|
| Java | 17 (`maven.compiler.release` = 17; README says 17 or 21 works) | Language; records, switch expressions, pattern matching for `instanceof`, `java.net.http` |
| JavaFX | 21.0.2 (`javafx-controls`, `javafx-fxml`) | Desktop UI toolkit (FXML is declared but the UI is built in code) |
| AtlantaFX | 2.0.1 (`atlantafx-base`) | `PrimerDark` theme, set in `Main.start` |
| Ikonli | 12.3.1 (`ikonli-javafx`, `ikonli-feather-pack`) | Feather icons on buttons |
| Jackson | 2.17.0 (`jackson-databind`, `-core`, `-annotations`) | Workflow JSON save/load, JSON parsing for extraction, pretty-printing |
| JUnit Jupiter | 5.10.2 (`junit-jupiter-api`, `-engine`, test scope) | Unit and integration tests |
| Maven | 3.8+ (README); plugins: compiler 3.13.0, surefire 3.2.5, javafx-maven-plugin 0.0.8 | Build, test, `mvn javafx:run` (main class `com.visualcoder.Main`) |
| JDK built-ins | `java.net.http.HttpClient`, `com.sun.net.httpserver.HttpServer` | Real HTTP calls; bundled local test API |

Artifact: `com.visualcoder:visual-code-runner:1.0.0-SNAPSHOT`, packaging `jar`.

---

## 2. Package Structure

```
com.visualcoder
├── Main.java            JavaFX entry point: applies theme + CSS, builds MainWindow
├── model/               Domain data shared by UI and engine (graph, run state, snapshots)
├── engine/              Validation, ordering, execution, HTTP, variables, JSON extraction
├── server/              Bundled local test API (LocalApiServer)
├── exception/           Custom checked exception (WorkflowException)
├── ui/                  JavaFX views: window, canvas, nodes, inspector, timeline, output, toolbar
└── util/                WorkflowFactory: sample workflow + JSON persistence
resources/styles/application.css   App palette layered on top of AtlantaFX PrimerDark
```

---

## 3. Classes and Interfaces (one line each)

### `com.visualcoder`
- **Main** - JavaFX `Application` subclass; sets the theme, loads CSS, shows `MainWindow`, calls `shutdown()` on stop.

### `model`
- **BlockType** (enum) - the three block kinds: `REQUEST`, `ASSERT_STATUS`, `EXTRACT_JSON`, each with a display name and description.
- **WorkflowNode** - one block: id, type, canvas x/y and a `Map<String,String>` of settings (method, url, headers, body, expectedStatus, jsonPath, variableName...); fills defaults per type.
- **Connection** - directed edge `sourceId -> targetId`; equality by both ids.
- **Workflow** - the graph: lists of nodes and connections with add/remove (removing a node removes its wires) and lookup helpers.
- **ExecutionContext** - per-run state: extracted variables plus the latest HTTP exchange (status, body, request info) that Assert/Extract blocks read.
- **ExecutionSnapshot** - immutable record of one executed step (status, message, HTTP status, request/response text, variables at that moment, error, duration); built via `Builder`.
- **ExecutionResult** - immutable outcome of a run: success flag, unmodifiable snapshot list, total duration.

### `engine`
- **WorkflowEngine** (interface) - contract for running a workflow; `execute(Workflow)`, `execute(Workflow, Consumer<ExecutionSnapshot>)` and default `setBaseUrl`.
- **RealWorkflowEngine** - validates, orders, then executes each block for real; one snapshot per block; stops on first failure; honours thread interruption.
- **MockWorkflowEngine** - demo engine producing clearly labelled simulated responses with a per-step delay; no network.
- **WorkflowValidator** - pure graph/config checks returning `ValidationError`s, plus Kahn topological ordering.
- **ValidationError** (record) - a readable message plus the ids of the blocks concerned.
- **HttpRequestExecutor** - sends one fully resolved request via `HttpClient` and translates every failure into `WorkflowException`.
- **HttpResponseData** - immutable capture of one HTTP exchange (request side and response side, duration).
- **VariableResolver** - substitutes `{name}` / `{{name}}` in URL, headers and body; strict mode throws on undefined variables.
- **UrlResolver** - prepends the Base URL to paths that start with `/`; default `http://localhost:8080/api`.
- **JsonPathExtractor** - extracts a value from a JSON string using a documented JSONPath subset (Jackson `JsonNode` walk).

### `server`
- **LocalApiServer** - `com.sun.net.httpserver` server on port 8080 (`/api/login`, `/api/users/{id}`, `/api/orders/{userId}`, `/api/health`) with a 4-thread daemon pool; inner `LoginHandler`, `UsersHandler`, `OrdersHandler`, `HealthHandler` implement `HttpHandler`.

### `exception`
- **WorkflowException** - checked exception for validation/execution failures; optional `nodeId`.

### `ui`
- **MainWindow** - `BorderPane` controller: wires all panels, owns both engines and the local API, runs workflows on a background `Task`, handles save/load.
- **Toolbar** - top bar: Run/Stop, engine toggle (Real/Mock), Base URL field, Local API button with status dot, status text.
- **BlockPalette** - left rail: draggable block buttons plus New / Open / Save / Clear / Sample actions.
- **NodeCanvas** - zoomable, pannable `ScrollPane` hosting `NodeView`s and bezier wires; handles drop, connect, delete, selection, live validation highlighting and `showStep` rewind.
- **NodeView** - visual block with input/output ports, status chip, duration, warning marker; drag to move.
- **InspectorPanel** - right pane: form for the selected block's settings with live updates; shows run summary.
- **TimelinePanel** - step cards, First/Prev/Next/Last buttons and the time-travel slider; fires a callback when a snapshot is selected.
- **OutputPanel** - tabbed bottom panel: Timeline, Console, Response, Request, Variables, Errors.
- **OutputPanel.VariableRow** - table row (name/value) for the Variables tab.

### `util`
- **WorkflowFactory** - builds the 5-step sample workflow and new nodes; Jackson `toJson` / `fromJson` / `saveToFile` / `loadFromFile`.

---

## 4. Module Descriptions

**Canvas / editor** (`NodeCanvas`, `NodeView`, `BlockPalette`, `InspectorPanel`). Blocks are added by drag-drop (the drag payload is the `BlockType` name) or by clicking the palette. Output port to input port drag creates a `Connection`. Delete/Backspace removes the selection. Middle/right mouse pans; Ctrl+scroll or +/- buttons zoom. Editing a block in the Inspector refreshes the node, re-runs validation and clears stale run colours.

**Validator** (`WorkflowValidator`). Checks: empty workflow, null/duplicate ids, missing type, per-type config (URL, method, timeout, expected status 100-599, JSON path, variable name), bad connections (self, dangling, duplicate), branching/merging (>1 in/out), Assert/Extract without an upstream Request, cycles, more than one start or non-Request start, and variables used before an Extract block defines them. It is pure and cheap, so the canvas calls it on every edit (`revalidate`) to mark bad blocks.

**Engines** (`WorkflowEngine`, `RealWorkflowEngine`, `MockWorkflowEngine`). Both implement the same interface and both refuse invalid workflows. `RealWorkflowEngine` creates a fresh `ExecutionContext`, loops through the ordered blocks, converts every outcome (including exceptions) into a snapshot, and halts on the first non-SUCCESS step. Statuses: `SUCCESS`, `FAILED`, `CANCELLED`. The Request block succeeds if the exchange completes; judging the status code is the Assert block's job.

**HTTP executor** (`HttpRequestExecutor`, `HttpResponseData`). Validates method (GET/POST/PUT/DELETE) and URL (absolute http/https with a host), parses headers (`Key: Value` per line, `#` comments), skips headers the JDK forbids (`connection`, `content-length`, `expect`, `host`, `upgrade`), applies connect (10 s) and request (15 s) timeouts, follows redirects, returns an `HttpResponseData`.

**Variable resolver** (`VariableResolver`, `UrlResolver`). Placeholders `{name}` and `{{name}}`; names may use letters, digits, `_`, `.`, `-`, so JSON braces in bodies are untouched. `resolveStrict` throws listing every missing variable; `resolveLenient` leaves unknown ones in place. `UrlResolver.join` adds the Base URL to paths beginning with `/`.

**JSON extractor** (`JsonPathExtractor`). Supports `userId`, `$.userId`, `$.a.b`, `$.orders[0].id`, `$[0].name`, `orders.0.id`, `$`. Rejects wildcards, recursive descent and filters with a named error. Never returns a silent null: missing or null nodes throw. Numbers become Integer/Long/Double; objects/arrays become compact JSON text.

**Timeline / time travel** (`ExecutionSnapshot`, `TimelinePanel`, `NodeCanvas.showStep`, `OutputPanel.displaySnapshot`). Each step produces an immutable snapshot containing the variables as they were then. Selecting a step (card click, buttons or slider) calls one callback in `MainWindow` that (1) shows that step's request/response/variables, (2) calls `NodeCanvas.showStep(snapshots, index)` which resets every node and re-applies statuses of steps 0..index, and (3) selects the block. No API call is repeated. A `syncing` flag stops the slider and selection from re-triggering each other.

**Local API server** (`LocalApiServer`). Demo data only: users 101/102, credentials `testuser/password123` and `seconduser/password456`. `start()`/`stop()` are `synchronized`, a bound port gives a friendly "already in use" error, and the handlers answer 200/400/401/404/405 as JSON. It also has its own `main` to run standalone. `MainWindow` auto-starts it when a Real run targets `localhost:8080`.

**Persistence** (`WorkflowFactory`). A static Jackson `ObjectMapper` (indented output, unknown properties ignored). Model classes carry `@JsonCreator`/`@JsonProperty`; `ExecutionContext`'s transient run fields are `@JsonIgnore`. Save/Open use `FileChooser` with `*.json`.

---

## 5. Exception Handling

### Custom exceptions
| Exception | File | Purpose |
|---|---|---|
| `WorkflowException extends Exception` (checked) | `exception/WorkflowException.java` | Single custom exception for validation and execution failures. Four constructors (message, message+cause, nodeId+message, nodeId+message+cause); `getNodeId()` identifies the block when known. Thrown by validator, URL/variable resolvers, JSON extractor, HTTP executor and both engines. |

### Important try/catch blocks
| File (method) | Catches | Purpose |
|---|---|---|
| `engine/RealWorkflowEngine.executeNode` | `WorkflowException`, `RuntimeException` | Turns any block failure into a `FAILED` snapshot so the run ends cleanly with history intact; runtime errors get a class-name prefix. |
| `engine/RealWorkflowEngine.parseTimeout`, `executeAssertStatus` | `NumberFormatException` | Re-throws as `WorkflowException` with a readable "should be a number" message. |
| `engine/HttpRequestExecutor.execute` | `HttpTimeoutException`, `ConnectException`, `UnknownHostException`, `IOException`, `InterruptedException` | Maps each transport failure to a distinct user-safe message. On interrupt it calls `Thread.currentThread().interrupt()` to preserve cancellation. |
| `engine/HttpRequestExecutor.execute` | `IllegalArgumentException` (header), `IllegalArgumentException \| IllegalStateException` (build) | Reports invalid header names/values and unbuildable requests. |
| `engine/HttpRequestExecutor.parseUri` | `URISyntaxException` | "Malformed URL" message. |
| `engine/JsonPathExtractor.extract` / `isJson` | `JsonProcessingException` | "Response body is not valid JSON" error; `isJson` returns false instead. |
| `engine/WorkflowValidator.checkVariables` | `WorkflowException` | A cycle is already reported elsewhere, so variable checking just returns no errors. |
| `engine/MockWorkflowEngine.execute` | `InterruptedException`; `Exception` per node | Restores interrupt flag and aborts; converts a failing mock step into a `FAILED` snapshot. |
| `engine/MockWorkflowEngine.joinUrl` | `WorkflowException` | Falls back to the raw URL (mock only displays it). |
| `server/LocalApiServer.start` | `BindException` | Rethrows as `IOException` "Port 8080 is already in use...". |
| `server/LocalApiServer.stop` | `InterruptedException` | Restores interrupt flag while waiting for the pool. |
| `server/LocalApiServer.LoginHandler.handle` | `IOException` (bad JSON) + `finally { exchange.close(); }` | Answers 400 for invalid JSON; always closes the exchange. |
| `server/LocalApiServer.parseTrailingId` | `NumberFormatException` | Non-numeric id returns null, which the handler turns into a 404. |
| `server/LocalApiServer.readBody`, `sendJson` | try-with-resources | Closes request/response streams. |
| `ui/MainWindow.saveWorkflowToFile`, `loadWorkflowFromFile` | `Exception` | Shows an error dialog and logs; the app keeps running. |
| `ui/MainWindow.startLocalApi` | `IOException` | Shows "Local API Error" and updates the status dot. |
| `ui/MainWindow.runWorkflow` (`Task` handlers) | `setOnFailed` / `setOnCancelled` | Handles an exception thrown from `engine.execute` (e.g. validation) or a user cancel; restores the UI state. |
| `ui/NodeCanvas.handleDragOver`, `handleDragDropped` | `Exception` (ignored) | `BlockType.valueOf` on foreign drag content simply rejects the drop. |
| `ui/OutputPanel.displaySnapshot` | `Exception` | If the response is not JSON, shows the raw text instead of pretty-printed JSON. |
| `util/WorkflowFactory` | declares `throws IOException` | Lets the UI decide how to report save/load problems. |

---

## 6. Collections Used

| Collection | Where | Why |
|---|---|---|
| `ArrayList<WorkflowNode>`, `ArrayList<Connection>` | `Workflow` | Ordered, indexable, cheap append; order doubles as canvas order for deterministic sorting. |
| `LinkedHashMap<String,String>` | `WorkflowNode.config`; `HttpRequestExecutor.parseHeaders` | Key/value settings and headers that must keep insertion order (stable JSON output and UI). |
| `LinkedHashMap<String,Object>` | `ExecutionContext.variables`; `ExecutionSnapshot.variables` | Variable lookup by name with predictable display order in the Variables tab. Snapshot copy is wrapped with `Collections.unmodifiableMap`. |
| `Collections.unmodifiableList(new ArrayList<>(..))` | `ExecutionResult.snapshots` | Defensive copy so a finished run's history cannot be changed. |
| `List.copyOf` | `ValidationError` compact constructor | Immutable list of node ids inside a record. |
| `Set.of(...)` | `HttpRequestExecutor.SUPPORTED_METHODS`, `RESTRICTED_HEADERS` | Fixed, immutable sets with O(1) `contains`. |
| `Map.of(...)` | `LocalApiServer.USERS`, `CREDENTIALS`, `USER_IDS` | Small constant demo data tables. |
| `HashMap<String,NodeView>`, `HashMap<Connection,CubicCurve>` | `NodeCanvas` | Fast lookup of the view for a node id and of the wire for a connection (hence `Connection.equals`/`hashCode`). |
| `HashMap<String,Integer>` (in/out degree) | `WorkflowValidator.validate` | Counts edges per block with `merge(.., Integer::sum)`. |
| `LinkedHashMap<String,List<String>>` (adjacency), `LinkedHashMap<String,Integer>` (in-degree) | `WorkflowValidator.determineExecutionOrder`, `findCycle` | Graph representation; ordered so the sort is deterministic. |
| `ArrayDeque<String>` | `WorkflowValidator` | Queue for Kahn's algorithm; also used as a stack for the DFS helpers `chainLength`, `hasUpstreamRequest`. Faster than `LinkedList`. |
| `HashSet<String>` | `WorkflowValidator` (`seenIds`, `seenEdges`, `visited`) | Duplicate detection in O(1). |
| `LinkedHashSet<String>` | `VariableResolver.findMissing/findPlaceholders`; `WorkflowValidator.checkVariables` | De-duplicated names in order of first appearance, for readable error messages. |
| `LinkedList` (as `Queue<String>`) | `MockWorkflowEngine.determineExecutionOrder` | Older queue used by the mock's own ordering. |
| `ArrayList<ExecutionSnapshot>`, `ArrayList<HBox>` | `TimelinePanel` | Index-based access: selected step index maps to snapshot and its card. |
| `Optional<WorkflowNode>` | `Workflow.findNodeById` | Makes "not found" explicit instead of returning null. |
| `Stream` + `Collectors.toList()` | `Workflow.getOutgoing/IncomingConnections` | Filtering edges by endpoint. |
| `ExecutorService` (fixed pool of 4, daemon threads) | `LocalApiServer` | Lets the local server handle several requests at once. |

---

## 7. OOP Concepts with Examples

- **Encapsulation** - `ExecutionSnapshot` and `HttpResponseData` keep all fields `private final` and expose getters only. `ExecutionContext.getVariables()` returns an unmodifiable copy so callers cannot alter state. `Workflow.addConnection` rejects self-loops, nulls and duplicates internally.
- **Inheritance** - UI classes extend JavaFX types: `MainWindow extends BorderPane`, `Toolbar extends HBox`, `InspectorPanel/TimelinePanel/OutputPanel/BlockPalette extends VBox`, `NodeCanvas extends ScrollPane`, `NodeView extends StackPane`, `Main extends Application`. `WorkflowException extends Exception`.
- **Polymorphism** - `MainWindow` holds two `WorkflowEngine` references and picks one at run time (`useMock ? mockEngine : realEngine`), then calls `engine.execute(wf, listener)` without knowing which. `@Override` on `setBaseUrl`, `execute`, and `HttpHandler.handle` in each handler.
- **Interfaces** - `WorkflowEngine` (with `default` methods `setBaseUrl` and the listener-less `execute`); `HttpHandler` implemented by four server handlers; `Consumer`, `Predicate`, `Supplier`, `BiConsumer` used for UI callbacks (e.g. `TimelinePanel.setOnSnapshotSelected`).
- **Abstraction** - `HttpRequestExecutor` is deliberately free of workflow knowledge; it only knows "method, url, headers, body". Utility classes (`VariableResolver`, `UrlResolver`, `JsonPathExtractor`, `WorkflowValidator`) are `final` with private constructors and static methods.
- **Enums** - `BlockType` carries a display name and description via constructor and getters; used in `switch` expressions (`RealWorkflowEngine.executeNode`, `WorkflowNode.initDefaultConfig`), and as the drag-and-drop payload through `BlockType.valueOf`.
- **Records** - `ValidationError(String message, List<String> nodeIds)` with a compact constructor that null-guards and makes an immutable copy.
- **Immutability** - `ExecutionSnapshot`, `ExecutionResult`, `HttpResponseData` are `final` classes with final fields; collections are wrapped unmodifiable. Result: time-travel data cannot be changed after a run. (`ExecutionSnapshot` copies the variable map; the values themselves are shared references, but they are strings/numbers/booleans.)
- **Builder pattern** - `ExecutionSnapshot.builder()...build()` for a 12-field object.
- **Factory** - `WorkflowFactory.createNode`, `createSampleWorkflow`; `ExecutionResult.success(..)` / `failure(..)` static factories.
- **Method overloading** - `WorkflowException` constructors, `Workflow.removeConnection(Connection)` vs `removeConnection(String,String)`, `NodeView.setInvalid` (2 forms), `WorkflowEngine.execute` (2 forms).
- **Inner classes** - `LocalApiServer.*Handler` (nested), `ExecutionSnapshot.Builder`, `OutputPanel.VariableRow`, anonymous `Task<ExecutionResult>` in `MainWindow`.

---

## 8. Multithreading: How a Run Stays Off the UI Thread

1. `Run` is clicked on the **JavaFX Application Thread**. `MainWindow.runWorkflow()` does the cheap work there: reset colours, pre-flight `WorkflowValidator.validate`, optionally start the local API.
2. It creates a `javafx.concurrent.Task<ExecutionResult>` whose `call()` runs `engine.execute(wf, listener)`, and starts it on a new **daemon thread named `Workflow-Execution-Thread`**. All blocking work (HTTP calls, mock `Thread.sleep`) happens there.
3. After each block the engine calls the step listener on the worker thread. The listener wraps UI changes in `Platform.runLater(...)` so the timeline card and console line are added on the FX thread, live.
4. When the task finishes, `setOnSucceeded` / `setOnFailed` / `setOnCancelled` run **on the FX thread** automatically and update the status bar, summary and timeline (`setSnapshots`).
5. **Stop** calls `runningExecutionTask.cancel(true)`, which interrupts the worker. `RealWorkflowEngine` checks `Thread.currentThread().isInterrupted()` between blocks (records a `CANCELLED` snapshot) and `HttpRequestExecutor` re-asserts the interrupt flag on `InterruptedException`, so an in-flight request also unwinds. `Main.stop()` and window close call `MainWindow.shutdown()` to cancel the task and stop the API.
6. Other concurrency: `LocalApiServer` serves requests on a fixed pool of 4 daemon threads (`LocalApiServer-1..4`); its `start/stop/isRunning` are `synchronized`; the engines' `baseUrl` field is `volatile` because the FX thread writes it and the worker thread reads it.

---

## 9. Five Important Code Snippets

### 9.1 Topological sort (Kahn's algorithm) - `WorkflowValidator.determineExecutionOrder`
```java
Deque<String> queue = new ArrayDeque<>();
for (String id : nodeMap.keySet()) {
    if (inDegree.get(id) == 0) {
        queue.addLast(id);
    }
}
List<WorkflowNode> ordered = new ArrayList<>();
Set<String> visited = new LinkedHashSet<>();
while (!queue.isEmpty()) {
    String id = queue.pollFirst();
    if (!visited.add(id)) continue;
    ordered.add(nodeMap.get(id));
    for (String next : adjacency.getOrDefault(id, List.of())) {
        int remaining = inDegree.merge(next, -1, Integer::sum);
        if (remaining == 0) {
            queue.addLast(next);
        }
    }
}
if (ordered.size() != nodeMap.size()) { /* throw WorkflowException: cycle */ }
```
Blocks with no incoming wires start the queue; each processed block lowers the in-degree of its successors, which join the queue at zero. If some blocks are never reached, they form a cycle and a `WorkflowException` is thrown.

### 9.2 Snapshot creation - `RealWorkflowEngine.executeRequest`
```java
return ExecutionSnapshot.builder()
        .stepNumber(stepNumber)
        .nodeId(node.getId())
        .blockType(BlockType.REQUEST)
        .status(STATUS_SUCCESS)
        .message(message)
        .httpStatus(response.getStatusCode())
        .durationMs(response.getDurationMs())
        .requestInfo(requestInfo)
        .responseBody(response.getResponseBody())
        .variables(context.getVariables())
        .timestamp(System.currentTimeMillis())
        .build();
```
After every block the engine freezes the step's request, response and a copy of the variables into an immutable snapshot. Because `getVariables()` returns a copy, later steps cannot alter this one, which is what makes time travel safe.

### 9.3 Variable substitution - `VariableResolver.substitute`
```java
private static final Pattern PLACEHOLDER =
        Pattern.compile("\\{\\{([a-zA-Z0-9_.-]+)\\}\\}|\\{([a-zA-Z0-9_.-]+)\\}");

Matcher matcher = PLACEHOLDER.matcher(input);
StringBuilder out = new StringBuilder();
while (matcher.find()) {
    String name = nameOf(matcher);
    String replacement = variables.containsKey(name)
            ? String.valueOf(variables.get(name))
            : matcher.group(0);
    matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
}
matcher.appendTail(out);
return out.toString();
```
A regex finds `{name}` or `{{name}}` and replaces it with the stored value, leaving unknown names as-is. `resolveStrict` first checks `findMissing` and throws, so a request is never sent with a leftover placeholder; JSON braces do not match because names cannot contain quotes or colons.

### 9.4 HTTP request execution - `HttpRequestExecutor.execute`
```java
HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
        .timeout(timeout != null ? timeout : defaultRequestTimeout)
        .method(normalizedMethod, publisher);
// ... headers applied, restricted ones skipped ...
long start = System.currentTimeMillis();
try {
    HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
    long elapsed = System.currentTimeMillis() - start;
    Map<String, List<String>> responseHeaders = new LinkedHashMap<>(response.headers().map());
    return new HttpResponseData(normalizedMethod, uri.toString(), appliedHeaders, requestBody,
            response.statusCode(), responseHeaders, response.body(), elapsed);
} catch (HttpTimeoutException ex) {
    throw new WorkflowException("Request timed out after " + /* ms */ ": " + uri, ex);
} catch (ConnectException ex) { /* "Connection refused ..." */ }
```
The JDK `HttpClient` sends the request synchronously on the calling (worker) thread and the elapsed time is measured. The result is packed into an immutable `HttpResponseData`; each failure type becomes a `WorkflowException` with a specific message (the other catch blocks are omitted here).

### 9.5 Background-thread run - `MainWindow.runWorkflow`
```java
runningExecutionTask = new Task<>() {
    @Override
    protected ExecutionResult call() throws Exception {
        return engine.execute(wf, snapshot -> {
            Platform.runLater(() -> {
                timelinePanel.addSnapshot(snapshot);
                outputPanel.log(String.format("Step %d [%s]: %s",
                        snapshot.getStepNumber(), snapshot.getStatus(), snapshot.getMessage()));
            });
        });
    }
};
// ... setOnSucceeded / setOnFailed / setOnCancelled handlers ...
Thread execThread = new Thread(runningExecutionTask, "Workflow-Execution-Thread");
execThread.setDaemon(true);
execThread.start();
```
The engine runs inside a JavaFX `Task` on its own daemon thread, so the window never freezes. Each snapshot is pushed back to the UI with `Platform.runLater`, giving a live timeline while the workflow runs.

---

## 10. Test Summary

**11 test classes, 80 tests; `mvn test` result: 80 run, 0 failures, 0 errors, 0 skipped (BUILD SUCCESS).**

| Test class | Tests | Covers |
|---|---|---|
| `WorkflowTest` | 5 | Node defaults, connections, sample workflow structure, workflow JSON round trip, `ExecutionContext` placeholders. |
| `MockWorkflowEngineTest` | 2 | Mock engine runs the sample workflow; snapshot immutability. |
| `MockEngineFixesTest` | 4 | Mock engine regressions: missing wire rejected, bad extract path fails, headers substituted, invalid workflow never executed. |
| `engine/HttpRequestExecutorTest` | 7 | GET and POST, error status returned (not thrown), invalid URL, unsupported method, connection failure, header parsing. |
| `engine/JsonPathExtractorTest` | 11 | Simple, nested, array and root-array paths, quoted properties, missing property, index out of bounds, invalid JSON, explicit null, unsupported syntax, object/array values. |
| `engine/VariableResolverTest` | 9 | Substitution in URL, headers and body; JSON body left intact; undefined and multiple undefined variables; lenient mode; placeholder discovery. |
| `engine/UrlResolverTest` | 4 | Base URL prepended, trailing slash not doubled, full URL untouched, friendly error without Base URL. |
| `engine/WorkflowValidatorTest` | 16 | Valid sample, execution order, empty workflow, invalid connections, cycles, branching, disconnected/lone blocks, missing config, duplicate ids, bad expected status, variable used before/after extract, structured errors naming the block. |
| `engine/RealWorkflowEngineTest` | 14 | 5-step success, step listener, failing assertions (bad login, missing user, wrong expected status), bad extraction path, undefined variable, blocks without a Request, connection failure, validation before execution, historical variable state, snapshot immutability, per-run context isolation, execution order. |
| `engine/SampleWorkflowIntegrationTest` | 1 | The shipped sample workflow runs end to end against the local API and passes. |
| `server/LocalApiServerTest` | 7 | Login success/401, users and orders endpoints, 405 on wrong method, port already in use, start/stop lifecycle. |

---

## 11. Quick Facts for the Report

- Production code: 29 Java files under `src/main/java`; test code: 11 files.
- Three block types; the sample workflow is Login (POST) -> Check Login OK -> Grab User ID -> Get Orders (GET `/orders/{userId}`) -> Check Orders OK.
- Default Base URL: `http://localhost:8080/api`; a request URL starting with `/` gets it prepended, a full `http(s)://` URL is used as is.
- Failure policy: the run stops at the first block whose snapshot is not `SUCCESS`.
- Limitations (from the code and README): single linear path only (branching/merging rejected), JSONPath subset, assertions only on HTTP status, no undo/redo.
