use std::error::Error;
use std::time::Duration;
use serde::{ Deserialize, Serialize };
use tauri::Emitter; // 'Manager' gelöscht, um die Warnung zu beheben
use gray_matter::{ engine::YAML, Matter };

// Kanban Structs
#[derive(Serialize, Deserialize, Debug, Clone)]
enum TaskStatus {
    ToDo,
    InProgress,
    Done,
}

#[derive(Serialize, Deserialize, Debug, Clone)]
struct KanbanTask {
    id: String,
    title: String,
    status: TaskStatus,
    markdown_content: String,
}

#[derive(Deserialize)]
struct TaskFrontmatter {
    title: String,
    status: TaskStatus,
}


// Synchronization Server with other Peers
const SERVER_URL: &str = "http://localhost:8080/api/tasks";

fn save_task_to_local_disk(task: &KanbanTask) -> Result<(), std::io::Error> {
    let tasks_dir = std::path::Path::new("tasks");
    if !tasks_dir.exists() {
        std::fs::create_dir_all(tasks_dir)?;
    }
    let file_content = format!(
        "---\ntitle: {}\nstatus: {:?}\n---\n\n{}",
        task.title,
        task.status,
        task.markdown_content
    );
    let file_path = tasks_dir.join(format!("{}.md", task.id));
    std::fs::write(file_path, file_content)
}

#[tauri::command]
fn get_all_tasks() -> Result<Vec<KanbanTask>, String> {
    let mut tasks = Vec::new();
    let tasks_dir = std::path::Path::new("tasks");

    if !tasks_dir.exists() {
        return Ok(tasks);
    }

    let matter = Matter::<YAML>::new();
    if let Ok(entries) = std::fs::read_dir(tasks_dir) {
        for entry in entries.flatten() {
            let path = entry.path();
            if path.extension().and_then(|s| s.to_str()) == Some("md") {
                if let Ok(content) = std::fs::read_to_string(&path) {
                    // parse markdown file
                    if let Ok(parsed) = matter.parse::<gray_matter::Pod>(&content) {
                        
                        if let Some(pod_data) = parsed.data {
                            // parse task frontmatter data
                            if let Ok(frontmatter) = pod_data.deserialize::<TaskFrontmatter>() {
                                // extract id from filename
                                let id = path.file_stem().unwrap().to_string_lossy().to_string();

                                tasks.push(KanbanTask {
                                    id,
                                    title: frontmatter.title,
                                    status: frontmatter.status,
                                    markdown_content: parsed.content.to_string(),
                                });
                            }
                        }
                    }
                }
            }
        }
    }
    Ok(tasks)
}

#[tauri::command]
async fn update_task_from_ui(task: KanbanTask) -> Result<(), String> {
    println!("UI hat Task geändert: {}", task.title);

    save_task_to_local_disk(&task).map_err(|e| e.to_string())?;

    let client = reqwest::Client::new();
    let _ = client
        .post(SERVER_URL)
        .json(&task)
        .send().await
        .map_err(|e| format!("Server nicht erreichbar (lokal gespeichert): {}", e))?;

    Ok(())
}

#[tauri::command]
async fn trigger_manual_sync() -> Result<Vec<KanbanTask>, String> {
    let response = reqwest
        ::get(SERVER_URL).await
        .map_err(|e| format!("Fehler beim Server-Abruf: {}", e))?;

    let remote_tasks: Vec<KanbanTask> = response
        .json().await
        .map_err(|e| format!("Fehler beim JSON-Parsen: {}", e))?;

    for task in &remote_tasks {
        let _ = save_task_to_local_disk(task);
    }

    Ok(remote_tasks)
}

#[tokio::main]
async fn main() -> Result<(), Box<dyn Error>> {
    let app = tauri::Builder
        ::default()
        .invoke_handler(
            tauri::generate_handler![get_all_tasks, update_task_from_ui, trigger_manual_sync]
        )
        .build(tauri::generate_context!())
        .expect("Fehler beim Starten von Tauri");

    let app_handle = app.handle().clone();

    tokio::spawn(async move {
        let client = reqwest::Client::new();
        loop {
            tokio::time::sleep(Duration::from_secs(10)).await;

            if let Ok(response) = client.get(SERVER_URL).send().await {
                if let Ok(remote_tasks) = response.json::<Vec<KanbanTask>>().await {
                    for task in &remote_tasks {
                        let _ = save_task_to_local_disk(task);
                    }
                    let _ = app_handle.emit("git-tasks-refresh", remote_tasks);
                }
            }
        }
    });

    app.run(|_, _| {});
    Ok(())
}
