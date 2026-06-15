use axum::{
    routing::{get, post},
    extract::State,
    Json, Router,
};
use std::collections::HashMap;
use std::sync::{Arc, RwLock};
use serde::{Deserialize, Serialize};
use tower_http::cors::{Any, CorsLayer};

#[derive(Serialize, Deserialize, Debug, Clone)]
enum TaskStatus { ToDo, InProgress, Done }

#[derive(Serialize, Deserialize, Debug, Clone)]
struct KanbanTask {
    id: String,
    title: String,
    status: TaskStatus,
    markdown_content: String,
}

// Der geteilte In-Memory-Speicher für unsere Tasks
type SharedState = Arc<RwLock<HashMap<String, KanbanTask>>>;

#[tokio::main]
async fn main() {
    let shared_state = Arc::new(RwLock::new(HashMap::new()));

    // CORS-Sicherheitsregeln definieren, damit deine Tauri-App Daten senden darf
    let cors = CorsLayer::new()
        .allow_origin(Any)
        .allow_headers(Any)
        .allow_methods(Any);

    // Routen definieren
    let app = Router::new()
        .route("/api/tasks", get(get_tasks).post(update_task))
        .layer(cors)
        .with_state(shared_state);

    // Server auf Port 8080 starten (lauscht auf allen Schnittstellen für Docker)
    let listener = tokio::net::TcpListener::bind("0.0.0.0:8080").await.unwrap();
    println!("🚀 IronMD-Server läuft auf http://localhost:8080");
    axum::serve(listener, app).await.unwrap();
}

// GET /api/tasks -> Gibt alle gespeicherten Tasks als JSON-Array zurück
async fn get_tasks(State(state): State<SharedState>) -> Json<Vec<KanbanTask>> {
    let db = state.read().unwrap();
    let tasks: Vec<KanbanTask> = db.values().cloned().collect();
    Json(tasks)
}

// POST /api/tasks -> Speichert oder aktualisiert einen Task (Last-Write-Wins)
async fn update_task(State(state): State<SharedState>, Json(task): Json<KanbanTask>) {
    println!("➔ Task empfangen/aktualisiert: {}", task.title);
    let mut db = state.write().unwrap();
    db.insert(task.id.clone(), task);
}