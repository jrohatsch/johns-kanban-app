use std::error::Error;
use std::sync::Mutex;
use std::time::Duration;
use serde::{ Deserialize, Serialize };
use tauri::{Emitter, Manager}; 
use gray_matter::{ engine::YAML, Matter };

// Kanban Structs
#[derive(Serialize, Deserialize, Debug, Clone)]
#[serde(rename_all = "PascalCase")]
enum TaskStatus {
    ToDo,
    InProgress,
    Done,
}

#[derive(Serialize, Deserialize, Debug, Clone)]
struct KanbanTask {
    id: String,
    frontmatter: TaskFrontmatter,
    markdown_content: String,
}

#[derive(Serialize, Deserialize, Debug, Clone)]
struct TaskFrontmatter {
    title: String,
    status: TaskStatus,
    tags: Vec<String>,
}


// Global Appstate
struct AppState {
    server_address: Mutex<String>,
}


impl AppState {
    fn default() -> AppState {
        return AppState {
            server_address: Mutex::new("localhost:8080".to_string()),
        }
    }

    fn tasks_api(&self) -> String {
        let server_address = self.server_address.lock().unwrap();
        format!("http://{}/api/tasks", server_address)
    }
}


fn save_task_to_local_disk(task: &KanbanTask) -> Result<(), std::io::Error> {
    let tasks_dir = std::path::Path::new("tasks");
    if !tasks_dir.exists() {
        std::fs::create_dir_all(tasks_dir)?;
    }
    
    // Serialize status as string
    let status_str = match task.frontmatter.status {
        TaskStatus::ToDo => "ToDo",
        TaskStatus::InProgress => "InProgress",
        TaskStatus::Done => "Done",
    };

    let tags_str = task.frontmatter.tags.join(", ");
    
    let file_content = format!(
        "---\ntitle: {}\nstatus: {}\ntags: [{}]\n---\n\n{}",
        task.frontmatter.title,
        status_str,
        tags_str,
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
        println!("Tasks directory not found!");
        return Ok(tasks);
    }

    let matter = Matter::<YAML>::new();
    if let Ok(entries) = std::fs::read_dir(tasks_dir) {
        for entry in entries.flatten() {
            let path = entry.path();
            if path.extension().and_then(|s| s.to_str()) == Some("md") {
                println!("Reading file: {}", path.display());
                if let Ok(content) = std::fs::read_to_string(&path) {
                    // parse markdown file
                    if let Ok(parsed) = matter.parse::<gray_matter::Pod>(&content) {
                        
                        if let Some(pod_data) = parsed.data {
                            // parse task frontmatter data
                            match pod_data.deserialize::<TaskFrontmatter>() {
                                Ok(frontmatter) => {
                                    // extract id from filename
                                    let id = path.file_stem().unwrap().to_string_lossy().to_string();

                                    println!("Task loaded: {} (Status: {:?})", frontmatter.title, frontmatter.status);
                                    tasks.push(KanbanTask {
                                        id,
                                        frontmatter: frontmatter,
                                        markdown_content: parsed.content.to_string(),
                                    });
                                }
                                Err(e) => {
                                    println!("Error deserializing {}: {}", path.display(), e);
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    println!("Total tasks loaded: {}", tasks.len());
    Ok(tasks)
}

#[tauri::command]
async fn update_task_from_ui(state: tauri::State<'_,AppState>, task: KanbanTask) -> Result<(), String> {
    println!("UI updated task: {}", task.frontmatter.title);
    println!("   ID: {}", task.id);
    println!("   Status: {:?}", task.frontmatter.status);
    println!("   Content: {}", task.markdown_content);

    save_task_to_local_disk(&task).map_err(|e| {
        let err_msg = format!("Error saving to disk: {}", e);
        println!("{}", err_msg);
        err_msg
    })?;

    let client = reqwest::Client::new();
    match client
        .post(state.tasks_api())
        .json(&task)
        .send().await
    {
        Ok(response) => {
            println!("Task sent to server (Status: {})", response.status());
            Ok(())
        }
        Err(e) => {
            let err_msg = format!("Server unreachable (saved locally): {}", e);
            println!("{}", err_msg);
            Ok(()) // Still return OK since we saved locally
        }
    }
}

#[tauri::command]
async fn trigger_manual_sync(state: tauri::State<'_,AppState>) -> Result<Vec<KanbanTask>, String> {
    let response = reqwest
        ::get(state.tasks_api()).await
        .map_err(|e| format!("Fehler beim Server-Abruf: {}", e))?;

    let remote_tasks: Vec<KanbanTask> = response
        .json().await
        .map_err(|e| format!("Fehler beim JSON-Parsen: {}", e))?;

    for task in &remote_tasks {
        let _ = save_task_to_local_disk(task);
    }

    return Ok(remote_tasks)
}

// set the server url from the GUI
#[tauri::command]
async fn update_server_url(state: tauri::State<'_,AppState>, server_url: &str) -> Result<String,String> {
    println!("setting sync server url to {}", server_url);
    let mut server_address = state.server_address.lock().unwrap();
    *server_address = server_url.to_string();

    return Ok(server_address.to_string())
}



#[tokio::main]
async fn main() -> Result<(), Box<dyn Error>> {
    let app = tauri::Builder
        ::default()
        .manage(AppState::default())
        .invoke_handler(
            tauri::generate_handler![
                get_all_tasks, 
                update_task_from_ui, 
                trigger_manual_sync, 
                update_server_url
            ]
        )
        .build(tauri::generate_context!())
        .expect("Error initializing tauri");

    let app_handle = app.handle().clone();

    tokio::spawn(async move {
        let client = reqwest::Client::new();
        loop {
            tokio::time::sleep(Duration::from_secs(5)).await;

            let state = app_handle.state::<AppState>();
            let server_address = state.server_address.lock().unwrap().clone();

            if let Ok(response) = client.get(format!("http://{}/api/tasks", server_address)).send().await {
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


