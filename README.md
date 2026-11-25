# Visual Code Runner

A JavaFX desktop application for building API test workflows visually, running them, and stepping back through the recorded steps (time-travel debugging).

## Overview

You assemble a workflow from three block types on a canvas, connect them in a line, and press Run. The Real engine sends genuine HTTP requests with `java.net.http.HttpClient`; after every block it records an immutable snapshot (request, response, variables, status). A timeline slider then lets you rewind the canvas and the output panels to any earlier step without repeating any request. A local test API is bundled, so the sample workflow runs without any external service.

Blocks:

| Block | Purpose |
|---|---|
| Send Request | Sends GET, POST, PUT or DELETE to a web address, with optional headers and body. |
| Check Response | Checks that the previous response has the expected HTTP status. |
| Grab Value | Reads a field from the previous JSON response and stores it under a variable name. |

## Features

- **Canvas editor:** drag blocks from the left icon rail (or click them) onto a pannable, zoomable canvas. Connect an output port to an input port by dragging or by clicking each port in turn. Delete removes the selected block or wire.
- **Inspector:** edits the selected block with plain field names (for Grab Value: "Field to grab", e.g. `userId` or `user.id`, and "Remember it as"). Changes apply immediately.
- **Base URL:** a field in the top bar. A web address starting with `/` (for example `/login`) gets the Base URL prepended; a full `http://` or `https://` address is used as written. Default: `http://localhost:8080/api`.
- **Variables:** `{name}` or `{{name}}` in a request's address, headers or body is replaced with a value stored by an earlier Grab Value block. An undefined variable fails the step instead of sending a broken request. Literal JSON bodies such as `{"username": "testuser"}` are not affected.
- **Live validation:** the workflow is checked after every edit. Blocks with a problem get a red dashed border and a warning icon whose tooltip gives the reason. Checked: missing address, method, status or field, wire problems (self, duplicate, dangling), cycles, branching or merging, blocks with no incoming wire, Check Response or Grab Value without an earlier Send Request, and a variable used before it is grabbed. Pressing Run on an invalid workflow shows the reasons in a dialog and in the Errors tab, and nothing is sent.
- **Real | Mock toggle:** Real runs actual HTTP requests. Mock replays labelled, simulated responses with no network traffic. Both engines refuse invalid workflows.
- **Time travel:** after a run, a floating player bar over the canvas (first, previous, next, last buttons and a slider) and the step cards on the Timeline tab select a step. The canvas rewinds to that step (later blocks return to neutral, the chosen block is outlined) and the Response, Request and Variables tabs show that step's data.
- **Output panel:** tabs for Timeline, Console, Response (pretty-printed JSON), Request, Variables and Errors. It can be collapsed to its tab bar.
- **Local test API:** `com.sun.net.httpserver` server on `http://localhost:8080`. Started from the top bar button, or automatically when a Real run targets `localhost:8080`.
- **Save and open:** workflows are stored as JSON files.
- **Interface:** AtlantaFX `PrimerDark` theme with a small stylesheet on top, Ikonli Feather icons, a left icon rail (New, Open, Save, Clear, Sample, then the blocks), floating zoom controls (zoom in, zoom out, reset to 100%) at the bottom-right of the canvas, and the player bar at the bottom-centre.

## How to Run

Requirements: JDK 17 or newer, Maven 3.8 or newer.

```bash
mvn clean compile        # build
mvn test                 # run the tests
mvn clean javafx:run     # start the application
```

The local test API can also run on its own:

```bash
java -cp target/classes com.visualcoder.server.LocalApiServer 8080
```

## How to Use

The application opens with the 5-step sample workflow loaded (Sample on the rail reloads it):

1. **Send Request** `1. User Login`: `POST /login` with a JSON body.
2. **Check Response** `2. Check Login OK`: status should be 200.
3. **Grab Value** `3. Grab User ID`: field `userId`, remembered as `userId`.
4. **Send Request** `4. Get Orders`: `GET /orders/{userId}`.
5. **Check Response** `5. Check Orders OK`: status should be 200.

To run it:

1. Leave the Base URL as `http://localhost:8080/api` and the toggle on Real.
2. Press Run. The local API starts if needed, and blocks turn green one by one. Expect 5 steps, 5 successful, 0 failed.
3. Drag the slider in the player bar, or click a step card, to rewind. Open the Variables tab to see `userId` appear at step 3 and the resolved URL `.../orders/101` in the Request tab at step 4.
4. Switch the toggle to Mock and run again to see the simulated version.

To see validation: delete a wire or clear the address of a Send Request block. The affected blocks turn red immediately.

Canvas controls: pan with the middle or right mouse button; zoom with Ctrl + scroll or the zoom buttons; Esc cancels a wire being drawn; Delete or Backspace removes the selection.

### Local test API

| Endpoint | Response |
|---|---|
| `POST /api/login` | `200 {"token","userId","message"}`; `400` for invalid JSON; `401` for wrong credentials |
| `GET /api/users/{id}` | `200 {"userId","name","email"}`; `404` if unknown |
| `GET /api/orders/{userId}` | `200 {"userId","orders":[...]}`; `404` if unknown |
| `GET /api/health` | `200 {"status":"UP","port":8080}` |

Wrong HTTP methods get `405`. Demo credentials: `testuser` / `password123` (user 101) and `seconduser` / `password456` (user 102). The data is fixed and local.

### Field path syntax (Grab Value)

Supported: `userId`, `$.userId`, `data.userId`, `$.orders[0].orderId`, `orders.0.orderId`, `$[0].name`, `$`. Wildcards, recursive descent and filters are rejected with an error message. A missing or null field fails the step.

## Project Structure

```
VisualCodeRunner/
├── pom.xml
├── README.md
├── docs/report/                      Diagrams and notes for the project report
├── src/main/
│   ├── java/com/visualcoder/
│   │   ├── Main.java                 JavaFX entry point
│   │   ├── model/
│   │   │   ├── BlockType.java        Enum: REQUEST, ASSERT_STATUS, EXTRACT_JSON
│   │   │   ├── WorkflowNode.java     One block: id, type, position, settings
│   │   │   ├── Connection.java       Directed wire between two blocks
│   │   │   ├── Workflow.java         Blocks and wires
│   │   │   ├── ExecutionContext.java Variables and last HTTP exchange of one run
│   │   │   ├── ExecutionSnapshot.java Immutable record of one executed step
│   │   │   └── ExecutionResult.java  Immutable outcome of a run
│   │   ├── engine/
│   │   │   ├── WorkflowEngine.java       Engine interface
│   │   │   ├── RealWorkflowEngine.java   Real HTTP execution
│   │   │   ├── MockWorkflowEngine.java   Simulated demo mode
│   │   │   ├── WorkflowValidator.java    Validation and execution order
│   │   │   ├── ValidationError.java      Message plus affected block ids (record)
│   │   │   ├── HttpRequestExecutor.java  Sends one request via HttpClient
│   │   │   ├── HttpResponseData.java     Captured HTTP exchange
│   │   │   ├── VariableResolver.java     {name} substitution
│   │   │   ├── UrlResolver.java          Base URL + short path
│   │   │   └── JsonPathExtractor.java    JSONPath subset on Jackson
│   │   ├── server/
│   │   │   └── LocalApiServer.java       Bundled test API (port 8080)
│   │   ├── exception/
│   │   │   └── WorkflowException.java    Checked exception
│   │   ├── ui/
│   │   │   ├── MainWindow.java           Layout, run, save/load, wiring
│   │   │   ├── Toolbar.java              Top bar: Base URL, Real|Mock, Run, Stop, API
│   │   │   ├── BlockPalette.java         Left icon rail
│   │   │   ├── NodeCanvas.java           Canvas, wires, zoom/pan, rewind, validation styling
│   │   │   ├── NodeView.java             One block on the canvas
│   │   │   ├── InspectorPanel.java       Block settings form
│   │   │   ├── TimelinePanel.java        Step cards and time-travel player
│   │   │   └── OutputPanel.java          Console, Response, Request, Variables, Errors
│   │   └── util/
│   │       └── WorkflowFactory.java      Sample workflow, JSON save/load
│   └── resources/styles/application.css
└── src/test/java/com/visualcoder/
    ├── WorkflowTest.java
    ├── MockWorkflowEngineTest.java
    ├── MockEngineFixesTest.java
    ├── engine/
    │   ├── HttpRequestExecutorTest.java
    │   ├── JsonPathExtractorTest.java
    │   ├── VariableResolverTest.java
    │   ├── UrlResolverTest.java
    │   ├── WorkflowValidatorTest.java
    │   ├── RealWorkflowEngineTest.java
    │   └── SampleWorkflowIntegrationTest.java
    └── server/
        └── LocalApiServerTest.java
```

## Testing

```bash
mvn test
```

Result of the last run: 11 test classes, 80 tests, 0 failures, 0 errors, 0 skipped.

| Test class | Tests |
|---|---|
| `WorkflowTest` | 5 |
| `MockWorkflowEngineTest` | 2 |
| `MockEngineFixesTest` | 4 |
| `engine.HttpRequestExecutorTest` | 7 |
| `engine.JsonPathExtractorTest` | 11 |
| `engine.VariableResolverTest` | 9 |
| `engine.UrlResolverTest` | 4 |
| `engine.WorkflowValidatorTest` | 16 |
| `engine.RealWorkflowEngineTest` | 14 |
| `engine.SampleWorkflowIntegrationTest` | 1 |
| `server.LocalApiServerTest` | 7 |

They cover the model and JSON round trip, validation, URL and variable resolution, JSON extraction, real HTTP calls against the local API, the real and mock engines, snapshot immutability, and the end-to-end sample workflow. The JavaFX user interface has no automated tests.

## Tech Stack

| Component | Version |
|---|---|
| Java | 17 (release level; newer JDKs work) |
| JavaFX (controls, fxml) | 21.0.2 |
| AtlantaFX (`PrimerDark` theme) | 2.0.1 |
| Ikonli (javafx, feather pack) | 12.3.1 |
| Jackson (databind, core, annotations) | 2.17.0 |
| JUnit Jupiter | 5.10.2 |
| Maven plugins | compiler 3.13.0, surefire 3.2.5, javafx-maven-plugin 0.0.8 |

## Limitations

- One linear path only; branching and merging are rejected by validation.
- Check Response tests the HTTP status only.
- Grab Value supports a JSONPath subset (see above).
- No undo or redo.
