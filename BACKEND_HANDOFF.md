> **SUPERSEDED — kept for reference.**
> The backend described here has since been implemented and integrated.
> See [`BACKEND.md`](BACKEND.md) for what was actually built: `RealWorkflowEngine`,
> `HttpRequestExecutor`, `JsonPathExtractor`, `VariableResolver`, `WorkflowValidator` and
> `LocalApiServer`, plus the UI integration points and the test suite.
> The shared model classes and the `WorkflowEngine` interface described below were honoured
> as written; `ExecutionContext` gained additive per-run fields and nothing was renamed.

# BACKEND HANDOFF CONTRACT & INTEGRATION GUIDE
## Visual Code Runner — A Visual API Testing & Time-Travel Debugging Platform
**Author:** Frontend Team (Person 1)  
**Target:** Backend Developer (Person 2)  
**Status:** Backend implemented and integrated (see BACKEND.md)

---

## 1. Project Overview & Architecture

**Visual Code Runner** is a node-based visual API testing desktop application featuring time-travel debugging. 
The system is cleanly divided into:
- **Frontend (Person 1 - COMPLETED):** JavaFX 21 UI, node canvas, drag-and-drop workflow builder, inspector, time-travel timeline, output tab panels (response viewer, logs, variables), and a mock execution engine.
- **Backend (Person 2 - IMPLEMENTED):** Real HTTP request execution via Java `HttpClient`, JSON parsing & JSONPath evaluation via Jackson, runtime variable substitution, status assertions, and snapshot generation for every step.

```
+-------------------------------------------------------------------------------+
|                             VISUAL CODE RUNNER                                |
+-------------------------------------------------------------------------------+
|  UI Layer (JavaFX)                                                            |
|  - MainWindow, NodeCanvas, BlockPalette, InspectorPanel, TimelinePanel, Output|
+-------------------------------------------------------------------------------+
                                      |
                           Calls WorkflowEngine
                                      v
+-------------------------------------------------------------------------------+
|  Execution Layer                                                              |
|  - MockWorkflowEngine (Frontend testing)                                      |
|  - RealWorkflowEngine (implemented: real HTTP via java.net.http.HttpClient)    |
+-------------------------------------------------------------------------------+
                                      |
                           Uses Shared Contracts
                                      v
+-------------------------------------------------------------------------------+
|  Shared Models (com.visualcoder.model)                                        |
|  - Workflow, WorkflowNode, Connection, BlockType                              |
|  - ExecutionContext, ExecutionSnapshot, ExecutionResult                      |
+-------------------------------------------------------------------------------+
```

---

## 2. Package Structure & Code Map

Both frontend and backend code reside in the single Maven project:

```
src/main/java/com/visualcoder/
├── Main.java                        # JavaFX Application entrypoint
├── model/                           # SHARED DATA MODELS (DO NOT ALTER FIELDS/TYPES)
│   ├── BlockType.java               # Enum: REQUEST, ASSERT_STATUS, EXTRACT_JSON
│   ├── WorkflowNode.java            # Node id, type, x, y, config map
│   ├── Connection.java              # Directed wire (sourceId, targetId)
│   ├── Workflow.java                # Graph container: nodes + connections
│   ├── ExecutionContext.java        # Runtime variable store (variables map)
│   ├── ExecutionSnapshot.java       # Immutable time-travel state record
│   └── ExecutionResult.java         # Final result: success, snapshots, duration
├── engine/
│   ├── WorkflowEngine.java          # Shared execution interface
│   └── MockWorkflowEngine.java      # Simulated data engine (used for demo/tests)
├── exception/
│   └── WorkflowException.java       # Custom checked exception
├── ui/                              # JavaFX UI Components
│   ├── MainWindow.java
│   ├── NodeCanvas.java
│   ├── NodeView.java
│   ├── BlockPalette.java
│   ├── InspectorPanel.java
│   ├── TimelinePanel.java
│   ├── OutputPanel.java
│   └── Toolbar.java
└── util/
    └── WorkflowFactory.java         # Sample workflow builder & JSON mapper
```

---

## 3. Shared Model Classes & Exact Contracts

> **CRITICAL RULE:** Do NOT create duplicate versions of these classes. Person 2 must use these exact classes and package names.

### 3.1 `BlockType.java`
```java
package com.visualcoder.model;

public enum BlockType {
    REQUEST("HTTP Request", "Configure and send an HTTP request"),
    ASSERT_STATUS("Assert Status Code", "Validate response HTTP status code"),
    EXTRACT_JSON("Extract JSON Value", "Extract a value from JSON response using path");
}
```

### 3.2 `WorkflowNode.java`
Represents a block on the visual canvas.
- `String id`: Unique identifier (UUID).
- `BlockType type`: REQUEST, ASSERT_STATUS, or EXTRACT_JSON.
- `double x, y`: Visual canvas coordinates.
- `Map<String, String> config`: Node configuration map.

**Expected Config Keys:**
| BlockType | Config Key | Description | Example Value |
|---|---|---|---|
| `REQUEST` | `name` | Human-readable node label | `"User Login"` |
| `REQUEST` | `method` | HTTP method | `"GET"`, `"POST"`, `"PUT"`, `"DELETE"` |
| `REQUEST` | `url` | Target endpoint URL (supports `{var}`) | `"http://localhost:8080/api/users/{userId}"` |
| `REQUEST` | `headers` | Request headers (one per line) | `"Content-Type: application/json"` |
| `REQUEST` | `body` | Request payload (JSON/text) | `"{\"username\":\"test\"}"` |
| `ASSERT_STATUS` | `name` | Assertion label | `"Assert 200 OK"` |
| `ASSERT_STATUS` | `expectedStatus` | Expected HTTP code (string) | `"200"` |
| `ASSERT_STATUS` | `description` | Rule description | `"Validate login successful"` |
| `EXTRACT_JSON` | `name` | Extraction label | `"Extract User ID"` |
| `EXTRACT_JSON` | `jsonPath` | JSON property path | `"userId"`, `"token"`, `"orders[0].id"` |
| `EXTRACT_JSON` | `variableName` | Variable identifier to store into context | `"userId"` |

### 3.3 `Connection.java`
Represents a directed link between nodes.
- `String sourceId`: ID of source WorkflowNode.
- `String targetId`: ID of target WorkflowNode.

### 3.4 `Workflow.java`
- `List<WorkflowNode> nodes`
- `List<Connection> connections`
- Provides methods: `addNode()`, `removeNodeById()`, `addConnection()`, `removeConnection()`, `findNodeById()`, `getOutgoingConnections()`, `getIncomingConnections()`.

### 3.5 `ExecutionContext.java`
Runtime variable storage across steps.
- `Map<String, Object> variables`: Stores variables extracted in prior steps.
- `void setVariable(String name, Object value)`: Store extracted variable.
- `Object getVariable(String name)`: Retrieve variable.
- `String resolvePlaceholders(String text)`: Interpolates `{variableName}` or `{{variableName}}` with stored variable values.

### 3.6 `ExecutionSnapshot.java`
**Must be immutable!** Represents the state of the workflow at a specific execution step.
```java
public final class ExecutionSnapshot {
    private final int stepNumber;         // 1-based step counter
    private final String nodeId;          // ID of node executed
    private final BlockType blockType;    // Type of block
    private final String status;          // "SUCCESS", "FAILED", "RUNNING"
    private final String message;         // User-facing execution message
    private final Integer httpStatus;     // HTTP response code (e.g. 200, 404, or null)
    private final String requestInfo;     // Method, URL, outgoing headers & body
    private final String responseBody;    // Raw HTTP response body received
    private final Map<String, Object> variables; // Defensive copy of variables at this moment
    private final long timestamp;         // System.currentTimeMillis()
    private final String error;           // Error message or null if successful
}
```
Construct using `ExecutionSnapshot.builder()`.

### 3.7 `ExecutionResult.java`
```java
public final class ExecutionResult {
    private final boolean success;
    private final List<ExecutionSnapshot> snapshots; // Unmodifiable list
    private final long duration;                    // Total execution duration in ms
}
```

---

## 4. `WorkflowEngine` Interface & Implementation Steps

### 4.1 Interface Contract
`src/main/java/com/visualcoder/engine/WorkflowEngine.java`:
```java
public interface WorkflowEngine {
    ExecutionResult execute(Workflow workflow) throws WorkflowException;
    
    default ExecutionResult execute(Workflow workflow, Consumer<ExecutionSnapshot> stepListener) 
            throws WorkflowException {
        return execute(workflow);
    }
}
```

### 4.2 How Person 2 Should Implement the Real Backend
1. Create `com.visualcoder.engine.HttpWorkflowEngine` implementing `WorkflowEngine`.
2. Use Java 11+ standard `java.net.http.HttpClient` to make real HTTP calls:
   ```java
   HttpClient client = HttpClient.newBuilder()
       .connectTimeout(Duration.ofSeconds(10))
       .build();
   ```
3. Use Jackson `ObjectMapper` (`com.fasterxml.jackson.databind.ObjectMapper`) for parsing response JSON.
4. Maintain an `ExecutionContext` instance during execution.
5. In `execute(Workflow workflow, Consumer<ExecutionSnapshot> stepListener)`:
   - Determine execution order using topological sort on `workflow.getConnections()`.
   - Iterate through nodes in sequence:
     - **For `REQUEST`:**
       - Resolve placeholders in URL, headers, and body: `ctx.resolvePlaceholders(rawUrl)`.
       - Build and send `HttpRequest`.
       - Record response body and status code.
     - **For `ASSERT_STATUS`:**
       - Check if `lastHttpStatus == Integer.parseInt(expectedStatus)`.
       - If mismatch, record snapshot with `status="FAILED"`, `error="Status mismatch"`, and halt further execution.
     - **For `EXTRACT_JSON`:**
       - Parse `lastResponseBody` with Jackson `JsonNode root = mapper.readTree(lastResponseBody)`.
       - Extract value specified by `node.getConfigValue("jsonPath", ...)` and call `ctx.setVariable(varName, value)`.
     - Build immutable `ExecutionSnapshot`.
     - Notify `stepListener.accept(snapshot)` if non-null (this triggers real-time UI animation and live updates).
6. Return `ExecutionResult.success(...)` or `ExecutionResult.failure(...)`.

### 4.3 Switching UI from Mock to Real Engine
In `com.visualcoder.ui.MainWindow.java`, change line 38:
```java
// Replace:
this.workflowEngine = new MockWorkflowEngine(300);

// With:
this.workflowEngine = new HttpWorkflowEngine();
```

---

## 5. Local Test API Specifications

Person 2 must provide a local test server (e.g. using `com.sun.net.httpserver.HttpServer` or Spring Boot or mock server) listening on `http://localhost:8080`:

### Endpoint 1: User Login
- **Method:** `POST`
- **Path:** `/api/login`
- **Request Headers:** `Content-Type: application/json`
- **Request Body:**
  ```json
  {
    "username": "testuser",
    "password": "secret123"
  }
  ```
- **Response (200 OK):**
  ```json
  {
    "token": "real-token-abc-789",
    "userId": 101,
    "role": "admin"
  }
  ```

### Endpoint 2: Get Orders by User ID
- **Method:** `GET`
- **Path:** `/api/orders/{userId}` (e.g. `/api/orders/101`)
- **Request Headers:** `Authorization: Bearer <token>`
- **Response (200 OK):**
  ```json
  {
    "userId": 101,
    "orders": [
      {
        "orderId": 1,
        "item": "Laptop",
        "price": 1299.99,
        "status": "Delivered"
      },
      {
        "orderId": 2,
        "item": "Keyboard",
        "price": 89.50,
        "status": "Processing"
      }
    ]
  }
  ```

### Endpoint 3: Get User Details
- **Method:** `GET`
- **Path:** `/api/users/{id}` (e.g. `/api/users/101`)
- **Response (200 OK):**
  ```json
  {
    "userId": 101,
    "name": "Alex Developer",
    "email": "alex@example.com"
  }
  ```

---

## 6. Time-Travel Debugging Contract Rules

1. **Snapshots are strictly READ-ONLY:**
   - Navigating backwards and forwards in time NEVER re-sends HTTP requests.
   - All state must be preserved in the `ExecutionSnapshot` object.
2. **Defensive Copying:**
   - When creating an `ExecutionSnapshot`, clone or snapshot the `variables` map:
     `Collections.unmodifiableMap(new LinkedHashMap<>(context.getVariables()))`.
3. **Execution Halting on Failure:**
   - If an assertion fails or an HTTP network error occurs, produce a snapshot with `status="FAILED"`, populate `error`, and terminate the workflow loop cleanly so the user can inspect the exact failing state.
