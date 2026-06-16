use axum::{
    routing::{get, post},
    extract::State,
    Json, Router,
};
use std::collections::HashMap;
use std::sync::{Arc, RwLock};
use std::path::Path;
use serde::{Deserialize, Serialize};
use tower_http::cors::{Any, CorsLayer};

#[derive(Serialize, Deserialize, Debug, Clone)]
#[serde(rename_all = "PascalCase")]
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

// Speichert einen Task auf die Festplatte
fn save_task_to_disk(task: &KanbanTask) -> Result<(), std::io::Error> {
    let tasks_dir = Path::new("tasks");
    if !tasks_dir.exists() {
        std::fs::create_dir_all(tasks_dir)?;
    }
    
    let status_str = match task.status {
        TaskStatus::ToDo => "ToDo",
        TaskStatus::InProgress => "InProgress",
        TaskStatus::Done => "Done",
    };
    
    let file_content = format!(
        "---\ntitle: {}\nstatus: {}\n---\n\n{}",
        task.title,
        status_str,
        task.markdown_content
    );
    
    let file_path = tasks_dir.join(format!("{}.md", task.id));
    std::fs::write(file_path, file_content)
}

// Lädt alle Tasks von der Festplatte
fn load_tasks_from_disk() -> HashMap<String, KanbanTask> {
    let mut tasks = HashMap::new();
    let tasks_dir = Path::new("tasks");
    
    if !tasks_dir.exists() {
        return tasks;
    }
    
    if let Ok(entries) = std::fs::read_dir(tasks_dir) {
        for entry in entries.flatten() {
            let path = entry.path();
            if path.extension().and_then(|s| s.to_str()) == Some("md") {
                if let Ok(content) = std::fs::read_to_string(&path) {
                    // Parse das YAML-Format
                    if let Some(title_line) = content.lines().find(|l| l.starts_with("title:")) {
                        if let Some(status_line) = content.lines().find(|l| l.starts_with("status:")) {
                            let title = title_line.replace("title: ", "").trim().to_string();
                            let status_str = status_line.replace("status: ", "").trim().to_string();
                            
                            let status = match status_str.as_str() {
                                "ToDo" => TaskStatus::ToDo,
                                "InProgress" => TaskStatus::InProgress,
                                "Done" => TaskStatus::Done,
                                _ => TaskStatus::ToDo,
                            };
                            
                            // Markdown-Inhalt ist nach der "---" Trennung
                            let markdown_content = content
                                .split("---")
                                .nth(2)
                                .unwrap_or("")
                                .trim()
                                .to_string();
                            
                            let id = path.file_stem().unwrap().to_string_lossy().to_string();
                            
                            tasks.insert(id.clone(), KanbanTask {
                                id,
                                title,
                                status,
                                markdown_content,
                            });
                        }
                    }
                }
            }
        }
    }
    
    println!("📂 {} tasks loaded from disk", tasks.len());
    tasks
}

#[tokio::main]
async fn main() {
    // Load tasks from disk on startup
    let initial_tasks = load_tasks_from_disk();
    let shared_state = Arc::new(RwLock::new(initial_tasks));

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
    println!("➔ Task empfangen/aktualisiert: {} (Status: {:?})", task.title, task.status);
    
    // Save to disk
    if let Err(e) = save_task_to_disk(&task) {
        println!("❌ Error saving to disk: {}", e);
    } else {
        println!("✓ Task saved to disk");
    }
    
    // Save to memory
    let mut db = state.write().unwrap();
    db.insert(task.id.clone(), task);
    println!("✓ Task in memory. Total tasks: {}", db.len());
}