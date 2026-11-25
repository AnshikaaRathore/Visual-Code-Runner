# Visual Code Runner
> **A Visual API Testing and Time-Travel Debugging Platform**

Visual Code Runner is a modern desktop application that enables developers and QA engineers to visually construct API test workflows using draggable, interconnected nodes, execute them, and navigate backward and forward through saved execution snapshots using **Time-Travel Debugging**.

---

## Key Features

- **Visual Workflow Editor:** Drag-and-drop node graph canvas with smooth Unreal Blueprint / n8n-style cubic bezier wires and interactive connection handles.
- **Block Palette:** Organized block categories for:
  - **HTTP Request:** Full HTTP method configuration (GET, POST, PUT, DELETE), header editor, request body editor, and runtime variable interpolation (`{userId}`).
  - **Assert Status Code:** Validate HTTP response codes (e.g., 200 OK, 201 Created).
  - **Extract JSON Value:** Extract fields from responses into execution context variables.
- **Interactive Inspector:** Real-time property configuration pane with instantaneous bi-directional updates.
- **Time-Travel Debugger (Timeline):** Step backward and forward through historical snapshots. Inspect request payloads, formatted JSON responses, extracted variable states, and error diagnostics for any execution step without re-triggering API calls.
- **Output & Inspection Panel:** Tabbed interface with Console logs, Formatted Response JSON viewer, Runtime Variables table, and Assertion Diagnostics.
- **Real Execution Engine:** Sends actual HTTP requests with `java.net.http.HttpClient`, substitutes extracted variables into the URL, headers and body, evaluates assertions, and records an immutable snapshot after every step.
- **Bundled Local Test API:** A `com.sun.net.httpserver` server on `http://localhost:8080` exposing `/api/login`, `/api/users/{id}` and `/api/orders/{userId}`, so the whole application can be demonstrated without any external service.
- **Workflow Validation:** Cycles, branching, disconnected blocks, broken connections and missing block configuration are caught before execution and reported with readable messages.
- **Mock Workflow Engine:** Still selectable from the toolbar as an optional demo mode producing clearly labelled simulated responses.
- **Persistence:** Save and Open workflows as JSON.

---

## Technology Stack

- **Language:** Java 17 / 21
- **UI Framework:** JavaFX 21 (Controls, FXML)
- **Styling:** JavaFX CSS with Dark Theme (`#111318`, `#191D25`, `#8B7CFF` accent)
- **JSON Processing:** Jackson (`jackson-databind`, `jackson-core`, `jackson-annotations`)
- **Build System:** Apache Maven (`javafx-maven-plugin`)
- **Testing:** JUnit 5

---

## Project Structure

```
VisualCodeRunner/
├── pom.xml                          # Maven build definition with JavaFX 21 & Jackson
├── BACKEND.md                       # Backend implementation & integration guide
├── BACKEND_HANDOFF.md               # Original pre-implementation contract (reference)
├── README.md                        # Documentation & setup instructions
├── src/
│   ├── main/
│   │   ├── java/com/visualcoder/
│   │   │   ├── Main.java            # JavaFX Application entrypoint
│   │   │   ├── model/               # Shared backend & frontend contracts
│   │   │   │   ├── BlockType.java
│   │   │   │   ├── WorkflowNode.java
│   │   │   │   ├── Connection.java
│   │   │   │   ├── Workflow.java
│   │   │   │   ├── ExecutionContext.java
│   │   │   │   ├── ExecutionSnapshot.java
│   │   │   │   └── ExecutionResult.java
│   │   │   ├── engine/
│   │   │   │   ├── WorkflowEngine.java        # Shared interface (unchanged)
│   │   │   │   ├── MockWorkflowEngine.java    # Optional demo mode
│   │   │   │   ├── RealWorkflowEngine.java    # Real execution engine
│   │   │   │   ├── HttpRequestExecutor.java   # Real HTTP via HttpClient
│   │   │   │   ├── HttpResponseData.java      # Captured HTTP exchange
│   │   │   │   ├── JsonPathExtractor.java     # JSONPath subset (Jackson)
│   │   │   │   ├── VariableResolver.java      # {var} substitution
│   │   │   │   └── WorkflowValidator.java     # Validation + execution order
│   │   │   ├── server/
│   │   │   │   └── LocalApiServer.java        # Local test API (port 8080)
│   │   │   ├── exception/
│   │   │   │   └── WorkflowException.java
│   │   │   ├── ui/
│   │   │   │   ├── MainWindow.java
│   │   │   │   ├── NodeCanvas.java
│   │   │   │   ├── NodeView.java
│   │   │   │   ├── BlockPalette.java
│   │   │   │   ├── InspectorPanel.java
│   │   │   │   ├── TimelinePanel.java
│   │   │   │   ├── OutputPanel.java
│   │   │   │   └── Toolbar.java
│   │   │   └── util/
│   │   │       └── WorkflowFactory.java
│   │   └── resources/
│   │       └── styles/
│   │           └── application.css  # Dark theme stylesheet
│   └── test/
│       └── java/com/visualcoder/
│           ├── WorkflowTest.java
│           ├── MockWorkflowEngineTest.java
│           ├── engine/
│           │   ├── HttpRequestExecutorTest.java
│           │   ├── JsonPathExtractorTest.java
│           │   ├── VariableResolverTest.java
│           │   ├── WorkflowValidatorTest.java
│           │   ├── RealWorkflowEngineTest.java
│           │   └── SampleWorkflowIntegrationTest.java
│           └── server/
│               └── LocalApiServerTest.java
```

---

## Build & Run Instructions

### Prerequisites
- Java Development Kit (JDK 17 or higher)
- Apache Maven (3.8+)

Verify your environment:
```bash
java -version
mvn -version
```

### 1. Compile the Project
```bash
mvn clean compile
```

### 2. Run the Test Suite
```bash
mvn test
```
63 tests cover HTTP execution, JSON extraction, variable substitution, workflow validation,
snapshot immutability, the local API, and a full end-to-end run of the 5-step sample workflow.

### 3. Launch the Application
```bash
mvn clean javafx:run
```

### 4. Optional: run the local test API on its own
```bash
java -cp target/classes com.visualcoder.server.LocalApiServer 8080
```
You do not normally need this: the application starts the API automatically when you run a
workflow that targets `localhost:8080`, and you can also toggle it from the toolbar.

---

## How to Use the Application

1. **Load Sample Workflow:**
   - The application automatically launches with the 5-step demo workflow:
     1. `POST /api/login` (authenticates and generates `token` + `userId`)
     2. `Assert status code = 200`
     3. `Extract userId from JSON response` (stores `userId = 101`)
     4. `GET /api/orders/{userId}` (requests orders using extracted `{userId}`)
     5. `Assert status code = 200`
2. **Execute Workflow:**
   - Click the prominent **`▶ Run Workflow`** button in the top toolbar.
   - The **Real Engine** is selected by default. It starts the bundled Local Test API if the
     workflow targets `localhost:8080`, then sends genuine HTTP requests step by step with
     visual highlights on the canvas. Expect **5 steps, 5 successful, 0 failed**.
   - Switch the toolbar dropdown to **Mock Engine (demo)** to replay clearly labelled
     simulated responses instead, without any network traffic.
   - If the workflow has a problem (a cycle, a branch, a missing URL, an unconnected
     assertion), execution does not start and the reasons appear in a dialog and in the 
     **Errors** tab.
3. **Time-Travel Debugging:**
   - The **Timeline Panel** at the bottom records each step's snapshot.
   - Click any step card (e.g. `STEP 1`, `STEP 3`) or use the `◀ Prev` and `Next ▶` buttons.
   - Watch the **Output Panel** update instantaneously:
     - **Response Body Tab:** View the exact JSON payload returned at that specific moment.
     - **Runtime Variables Tab:** See which variables were defined in the execution context at that step.
     - **Request Details Tab:** Review the outgoing method, resolved URL, headers, and body.
4. **Build Custom Workflows:**
   - Drag blocks from the left **Block Palette** onto the canvas (or double-click a block).
   - Click and drag from an **Output Port** (right circle) to an **Input Port** (left circle) of another node to create directed wires.
   - Select any node to configure parameters in the **Inspector** on the right.
   - Press **Delete** or **Backspace** to remove selected nodes or connection wires.
   - Pan by dragging with the middle/right mouse button; zoom using the `＋` / `－` buttons or `Ctrl/Cmd + Scroll`.

---

## Local Test API

Started from the toolbar, or automatically when a workflow targets `localhost:8080`.

| Endpoint | Response |
|---|---|
| `POST /api/login` | `200 {"token":"mock-token-123","userId":101,"message":"Login successful"}`, `401` on bad credentials |
| `GET /api/users/{id}` | `200 {"userId","name","email"}`, `404` if unknown |
| `GET /api/orders/{userId}` | `200 {"userId","orders":[...]}`, `404` if unknown |
| `GET /api/health` | `200 {"status":"UP","port":8080}` |

Demo credentials: `testuser` / `password123` (userId 101). This is fixed demo data served
locally; no external or production system is involved.

---

## Variable Substitution

Use `{name}` or `{{name}}` in a request **URL, headers or body**. An `Extract JSON Value`
block stores the variable; later requests consume it:

```
Extract  $.userId  ->  userId = 101
Request  GET http://localhost:8080/api/orders/{userId}
Sent     GET http://localhost:8080/api/orders/101
```

An undefined variable fails the step with a clear message instead of sending a broken
request. Literal JSON bodies are untouched, so `{"username": "testuser"}` is safe.

---

## Backend Documentation

See [`BACKEND.md`](BACKEND.md) for the backend architecture, the execution pipeline, the
supported JSONPath subset, validation rules, snapshot and time-travel guarantees, the node
configuration keys, error handling, and how to extend the engine.

[`BACKEND_HANDOFF.md`](BACKEND_HANDOFF.md) is the original pre-implementation contract,
kept for reference.

---

## Known Limitations

- **Single path execution.** Branching and merging workflows are detected and refused with a
  validation message rather than executed in an arbitrary order.
- **JSONPath subset.** Wildcards, recursive descent and filter expressions are not supported;
  each is rejected with a named error. See `BACKEND.md` for the supported syntax.
- **Assertions cover HTTP status only.** Body and header assertions are not implemented.
- **Undo/redo** is not implemented; New, Clear, Save and Open are.
