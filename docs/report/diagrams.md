# Visual Code Runner - Report Diagrams

All diagrams are derived from the source in `src/main/java/com/visualcoder`. Render them with any Mermaid viewer (VS Code Mermaid preview, GitHub, https://mermaid.live).

---

## 1. System Architecture

```mermaid
flowchart TB
    subgraph UI["UI layer - JavaFX (com.visualcoder.ui)"]
        direction LR
        TB["Toolbar<br/>Run / Stop / Engine / Base URL / Local API"]
        BP["BlockPalette<br/>New / Open / Save / Clear / Sample"]
        NC["NodeCanvas + NodeView<br/>graph editor"]
        IP["InspectorPanel<br/>block configuration"]
        TL["TimelinePanel<br/>time-travel slider"]
        OP["OutputPanel<br/>console / response / variables / errors"]
        MW["MainWindow<br/>controller"]
    end

    subgraph ENG["Engine layer (com.visualcoder.engine)"]
        WE{{"WorkflowEngine<br/>interface"}}
        REAL["RealWorkflowEngine"]
        MOCK["MockWorkflowEngine"]
        VAL["WorkflowValidator<br/>validate + topological sort"]
        VR["VariableResolver"]
        UR["UrlResolver"]
        JP["JsonPathExtractor"]
        HX["HttpRequestExecutor"]
    end

    MODEL[("Model (com.visualcoder.model)<br/>Workflow, WorkflowNode, Connection,<br/>ExecutionContext, ExecutionSnapshot, ExecutionResult")]
    PERSIST["WorkflowFactory<br/>Jackson JSON"]
    FILE[/"workflow.json file"/]
    HC["java.net.http.HttpClient"]
    LAS["LocalApiServer<br/>localhost:8080 (com.sun.net.httpserver)"]
    EXT["External API<br/>any http(s) URL"]

    MW --> TB & BP & NC & IP & TL & OP
    MW -->|"Task on background thread"| WE
    MW -->|"start / stop"| LAS
    MW --> PERSIST --> FILE
    WE -.implemented by.-> REAL
    WE -.implemented by.-> MOCK
    REAL --> VAL
    REAL --> VR
    REAL --> UR
    REAL --> JP
    REAL --> HX
    MOCK --> VAL
    HX --> HC
    HC -->|"HTTP request"| LAS
    HC -->|"HTTP request"| EXT
    ENG <--> MODEL
    UI <--> MODEL
```

---

## 2. Use Case Diagram

```mermaid
flowchart LR
    U(["User"])

    subgraph SYS["Visual Code Runner"]
        UC1(["Add block"])
        UC2(["Connect blocks"])
        UC3(["Configure block"])
        UC4(["Set base URL"])
        UC5(["Run workflow<br/>Real or Mock engine"])
        UC5a(["Validate workflow"])
        UC6(["Rewind with<br/>time-travel slider"])
        UC7(["Save workflow"])
        UC8(["Load workflow"])
        UC9(["Start local API"])
    end

    U --- UC1
    U --- UC2
    U --- UC3
    U --- UC4
    U --- UC5
    U --- UC6
    U --- UC7
    U --- UC8
    U --- UC9

    UC5 -.->|"include"| UC5a
    UC9 -.->|"extend: started automatically when<br/>a run targets localhost:8080"| UC5
    UC6 -.->|"requires a finished run"| UC5
```

---

## 3a. Class Diagram - Model and Engine

```mermaid
classDiagram
    direction TB

    class BlockType {
        <<enumeration>>
        REQUEST
        ASSERT_STATUS
        EXTRACT_JSON
        -String displayName
        -String description
        +getDisplayName() String
        +getDescription() String
    }

    class Workflow {
        -List~WorkflowNode~ nodes
        -List~Connection~ connections
        +addNode(WorkflowNode)
        +removeNodeById(String) boolean
        +addConnection(Connection)
        +findNodeById(String) Optional
        +getOutgoingConnections(String) List
        +getIncomingConnections(String) List
    }

    class WorkflowNode {
        -String id
        -BlockType type
        -double x
        -double y
        -Map~String,String~ config
        +getConfigValue(String,String) String
        +setConfigValue(String,String)
        +getName() String
    }

    class Connection {
        -String sourceId
        -String targetId
    }

    class ExecutionContext {
        -Map~String,Object~ variables
        -Integer lastHttpStatus
        -String lastResponseBody
        +setVariable(String,Object)
        +getVariables() Map
        +recordHttpExchange(...)
        +hasHttpResponse() boolean
    }

    class ExecutionSnapshot {
        <<immutable>>
        -int stepNumber
        -String nodeId
        -BlockType blockType
        -String status
        -Integer httpStatus
        -Map~String,Object~ variables
        -String error
        +builder() Builder
        +isSuccess() boolean
    }

    class ExecutionResult {
        <<immutable>>
        -boolean success
        -List~ExecutionSnapshot~ snapshots
        -long duration
        +getSnapshotAt(int) ExecutionSnapshot
        +success(List,long)$ ExecutionResult
        +failure(List,long)$ ExecutionResult
    }

    class WorkflowEngine {
        <<interface>>
        +setBaseUrl(String)
        +execute(Workflow) ExecutionResult
        +execute(Workflow,Consumer) ExecutionResult
    }

    class RealWorkflowEngine {
        -HttpRequestExecutor httpExecutor
        -String baseUrl
        +execute(Workflow,Consumer) ExecutionResult
        -executeNode(...) ExecutionSnapshot
        -executeRequest(...) ExecutionSnapshot
        -executeAssertStatus(...) ExecutionSnapshot
        -executeExtractJson(...) ExecutionSnapshot
    }

    class MockWorkflowEngine {
        -long stepDelayMs
        -String baseUrl
        +execute(Workflow,Consumer) ExecutionResult
        +determineExecutionOrder(Workflow) List
    }

    class WorkflowValidator {
        <<utility>>
        +validate(Workflow)$ List~ValidationError~
        +validateOrThrow(Workflow)$
        +determineExecutionOrder(Workflow)$ List
    }

    class ValidationError {
        <<record>>
        String message
        List~String~ nodeIds
    }

    class HttpRequestExecutor {
        -HttpClient client
        +execute(method,url,headers,body,timeout) HttpResponseData
        +parseHeaders(String)$ Map
    }

    class HttpResponseData {
        <<immutable>>
        -int statusCode
        -String responseBody
        -long durationMs
        +toRequestInfo() String
    }

    class WorkflowException {
        -String nodeId
    }

    Workflow "1" *-- "0..*" WorkflowNode
    Workflow "1" *-- "0..*" Connection
    WorkflowNode --> BlockType
    ExecutionSnapshot --> BlockType
    ExecutionResult "1" *-- "0..*" ExecutionSnapshot
    WorkflowEngine <|.. RealWorkflowEngine
    WorkflowEngine <|.. MockWorkflowEngine
    WorkflowEngine ..> Workflow : executes
    WorkflowEngine ..> ExecutionResult : returns
    RealWorkflowEngine --> HttpRequestExecutor
    RealWorkflowEngine ..> WorkflowValidator
    RealWorkflowEngine ..> ExecutionContext : one per run
    RealWorkflowEngine ..> ExecutionSnapshot : creates
    MockWorkflowEngine ..> WorkflowValidator
    WorkflowValidator ..> ValidationError
    HttpRequestExecutor ..> HttpResponseData
    WorkflowEngine ..> WorkflowException : throws
    Exception <|-- WorkflowException
```

---

## 3b. Class Diagram - UI, Server and Utilities

```mermaid
classDiagram
    direction TB

    class Main {
        +start(Stage)
        +stop()
        +main(String[])$
    }

    class MainWindow {
        -Toolbar toolbar
        -BlockPalette blockPalette
        -NodeCanvas nodeCanvas
        -InspectorPanel inspectorPanel
        -TimelinePanel timelinePanel
        -OutputPanel outputPanel
        -WorkflowEngine realEngine
        -WorkflowEngine mockEngine
        -LocalApiServer localApiServer
        -Task runningExecutionTask
        -runWorkflow()
        -stopWorkflow()
        -saveWorkflowToFile()
        -loadWorkflowFromFile()
        -toggleLocalApi()
        +shutdown()
    }

    class Toolbar {
        -ObjectProperty engineMode
        -TextField txtBaseUrl
        +isMockEngineSelected() boolean
        +getBaseUrl() String
        +setRunning(boolean)
        +setLocalApiRunning(boolean,int)
    }

    class BlockPalette {
        -Consumer onBlockClicked
    }

    class NodeCanvas {
        -Workflow workflow
        -Map~String,NodeView~ nodeViews
        -Map~Connection,CubicCurve~ connectionCurves
        +addNode(BlockType,double,double) WorkflowNode
        +addConnection(String,String)
        +showStep(List,int)
        +revalidate() List
        +applyValidation(List)
    }

    class NodeView {
        -WorkflowNode node
        -Circle inputPort
        -Circle outputPort
        +setExecutionStatus(String)
        +setInvalid(boolean,String,boolean)
    }

    class InspectorPanel {
        -WorkflowNode currentNode
        +inspectNode(WorkflowNode)
        +setRun(List,int)
    }

    class TimelinePanel {
        -List~ExecutionSnapshot~ snapshots
        -Slider slider
        -BiConsumer onSnapshotSelected
        +addSnapshot(ExecutionSnapshot)
        +setSnapshots(List)
        +selectStep(int)
    }

    class OutputPanel {
        -TextArea txtConsole
        -TableView tableVariables
        +log(String)
        +displaySnapshot(ExecutionSnapshot)
        +showValidationErrors(List)
    }

    class LocalApiServer {
        -HttpServer server
        -ExecutorService executor
        +start() synchronized
        +stop() synchronized
        +isRunning() boolean
    }

    class HttpHandler {
        <<interface>>
        +handle(HttpExchange)
    }

    class WorkflowFactory {
        <<utility>>
        +createSampleWorkflow()$ Workflow
        +toJson(Workflow)$ String
        +saveToFile(Workflow,File)$
        +loadFromFile(File)$ Workflow
    }

    class WorkflowEngine {
        <<interface>>
    }

    class Application {
        <<JavaFX>>
    }

    class BorderPane
    class VBox
    class HBox
    class ScrollPane
    class StackPane

    Application <|-- Main
    BorderPane <|-- MainWindow
    HBox <|-- Toolbar
    VBox <|-- BlockPalette
    VBox <|-- InspectorPanel
    VBox <|-- TimelinePanel
    VBox <|-- OutputPanel
    ScrollPane <|-- NodeCanvas
    StackPane <|-- NodeView

    Main --> MainWindow
    MainWindow *-- Toolbar
    MainWindow *-- BlockPalette
    MainWindow *-- NodeCanvas
    MainWindow *-- InspectorPanel
    MainWindow *-- TimelinePanel
    MainWindow *-- OutputPanel
    MainWindow --> WorkflowEngine : realEngine / mockEngine
    MainWindow --> LocalApiServer
    MainWindow ..> WorkflowFactory : save / load
    NodeCanvas "1" *-- "0..*" NodeView
    HttpHandler <|.. LoginHandler
    HttpHandler <|.. UsersHandler
    HttpHandler <|.. OrdersHandler
    HttpHandler <|.. HealthHandler
    LocalApiServer *-- LoginHandler
    LocalApiServer *-- UsersHandler
    LocalApiServer *-- OrdersHandler
    LocalApiServer *-- HealthHandler
```

---

## 4. Activity Diagram - Pressing Run

```mermaid
flowchart TD
    A([User presses Run]) --> B{"Canvas empty?"}
    B -- Yes --> B1["Show 'Cannot Run' alert"] --> Z([End])
    B -- No --> C["Reset node colours and timeline<br/>Pick engine (Real or Mock), set Base URL"]
    C --> D["WorkflowValidator.validate (FX thread)"]
    D --> E{"Any validation errors?"}
    E -- Yes --> E1["Mark offending blocks red<br/>Show alert, log lines, Errors tab"] --> Z
    E -- No --> F{"Real engine and targets<br/>localhost:8080 and API stopped?"}
    F -- Yes --> F1["Start LocalApiServer"] --> G
    F -- No --> G["Disable Run, enable Stop<br/>Start Task on Workflow-Execution-Thread"]
    G --> H["engine.execute: validateOrThrow again<br/>Topological sort (Kahn) gives execution order<br/>New ExecutionContext"]
    H --> I{"More blocks left?"}
    I -- No --> N
    I -- Yes --> J{"Thread interrupted<br/>(Stop pressed)?"}
    J -- Yes --> J1["Snapshot CANCELLED"] --> N
    J -- No --> K["Execute block:<br/>REQUEST / ASSERT_STATUS / EXTRACT_JSON"]
    K --> L["Build immutable ExecutionSnapshot<br/>(SUCCESS or FAILED)"]
    L --> M["Notify step listener<br/>Platform.runLater: timeline card + console log"]
    M --> M1{"Snapshot status<br/>is SUCCESS?"}
    M1 -- No --> N
    M1 -- Yes --> I
    N["Return ExecutionResult<br/>(success flag, snapshots, duration)"] --> O["onSucceeded on FX thread:<br/>status bar, summary log"]
    O --> P["Timeline shows all snapshots,<br/>lands on last step; slider enabled"]
    P --> Z
```
