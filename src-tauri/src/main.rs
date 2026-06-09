use futures::stream::StreamExt;
use libp2p::{
    gossipsub, identity, kad, noise, tcp, yamux,
    swarm::{NetworkBehaviour, SwarmEvent},
    Multiaddr, PeerId, SwarmBuilder,
};
use std::error::Error;
use std::time::Duration;
use std::sync::Mutex;
use serde::{Deserialize, Serialize};
use tauri::{AppHandle, Emitter, State};

// --- KANBAN DATENSTRUKTUREN ---
#[derive(Serialize, Deserialize, Debug, Clone)]
enum TaskStatus { ToDo, InProgress, Done }

#[derive(Serialize, Deserialize, Debug, Clone)]
struct KanbanTask {
    id: String,
    title: String,
    status: TaskStatus,
    priority: String,
    markdown_content: String,
}

#[derive(Serialize, Deserialize, Debug, Clone)]
enum KanbanNetworkEvent {
    TaskUpdated(KanbanTask),
    Connect(String), // <--- NEU: Für Verbindungsbefehle aus der UI
}

// Globaler Zustand für Tauri, um Nachrichten ins P2P-Netzwerk zu schicken
struct AppState {
    p2p_sender: Mutex<tokio::sync::mpsc::UnboundedSender<KanbanNetworkEvent>>,
}

#[derive(NetworkBehaviour)]
struct MyBehaviour {
    gossipsub: gossipsub::Behaviour,
    kademlia: kad::Behaviour<kad::store::MemoryStore>,
}

// --- TAURI COMMANDS (Schnittstelle zu SvelteKit) ---

// Befehl für die UI, um manuell eine P2P-Adresse anzufordern/zu verbinden
#[tauri::command]
fn connect_to_peer(address: String, state: State<'_, AppState>) -> Result<(), String> {
    println!("UI fordert Verbindung an zu: {}", address);
    let sender = state.p2p_sender.lock().unwrap();
    
    // Adresse in den Channel werfen
    if let Err(e) = sender.send(KanbanNetworkEvent::Connect(address)) {
        return Err(format!("Kanal-Fehler: {}", e));
    }
    Ok(())
}

// Befehl für die UI, wenn eine Karte verschoben/editiert wurde
#[tauri::command]
fn update_task_from_ui(task: KanbanTask, state: State<'_, AppState>) -> Result<(), String> {
    println!("UI hat Task geändert: {}", task.title);
    let sender = state.p2p_sender.lock().unwrap();
    let _ = sender.send(KanbanNetworkEvent::TaskUpdated(task));
    Ok(())
}

// --- HILFSFUNKTION: SPEICHERN ---
fn save_task_to_disk(task: &KanbanTask) -> Result<(), Box<dyn Error>> {
    let tasks_dir = std::path::Path::new("tasks");
    if !tasks_dir.exists() {
        std::fs::create_dir(tasks_dir)?;
    }
    let file_content = format!(
        "---\nid: {}\ntitle: {}\npriority: {}\n---\n\n{}", 
        task.id, task.title, task.priority, task.markdown_content
    );
    let file_path = tasks_dir.join(format!("{}.md", task.id));
    std::fs::write(file_path, file_content)?;
    Ok(())
}

// --- MAIN FUNCTION ---
#[tokio::main]
async fn main() -> Result<(), Box<dyn Error>> {
    // 1. Channel für die Kommunikation von Tauri -> P2P Netzwerk erstellen
    let (tx, mut rx) = tokio::sync::mpsc::unbounded_channel::<KanbanNetworkEvent>();

    // 2. Generiere P2P Identität
    let local_key = identity::Keypair::generate_ed25519();
    let local_peer_id = PeerId::from(local_key.public());
    println!("Lokale Peer-ID: {local_peer_id}");

    // 3. P2P Swarm aufbauen
    let mut swarm = SwarmBuilder::with_existing_identity(local_key)
        .with_tokio()
        .with_tcp(tcp::Config::default(), noise::Config::new, yamux::Config::default)?
        .with_behaviour(|key| {
            let gossipsub_config = gossipsub::ConfigBuilder::default()
                .heartbeat_interval(Duration::from_secs(1))
                .validation_mode(gossipsub::ValidationMode::Strict)
                .build()
                .map_err(|msg| std::io::Error::new(std::io::ErrorKind::Other, msg))?;
            let gossipsub = gossipsub::Behaviour::new(gossipsub::MessageAuthenticity::Signed(key.clone()), gossipsub_config)?;
            let kademlia = kad::Behaviour::new(local_peer_id, kad::store::MemoryStore::new(local_peer_id));
            Ok(MyBehaviour { gossipsub, kademlia })
        })?
        .build();

    let topic = gossipsub::IdentTopic::new("kanban-global-sync");
    swarm.behaviour_mut().gossipsub.subscribe(&topic)?;
    swarm.listen_on("/ip4/0.0.0.0/tcp/0".parse()?)?;

    // 4. TAURI INITIALISIEREN (und AppHandle für P2P-Kanal bereitstellen)
    let app = tauri::Builder::default()
        .manage(AppState { p2p_sender: Mutex::new(tx) })
        .invoke_handler(tauri::generate_handler![update_task_from_ui, connect_to_peer])
        .build(tauri::generate_context!())
        .expect("Fehler beim Starten von Tauri");

    let app_handle = app.handle().clone();

    // 5. ASYNCHRONEN NETZWERK-THREAD STARTEN
    tokio::spawn(async move {
        loop {
            tokio::select! {
                // Nachrichten aus der Tauri-UI abfangen und ins globale P2P-Netz jagen
                Some(event) = rx.recv() => {
                    match event {
                        KanbanNetworkEvent::TaskUpdated(task) => {
                            if let Ok(bytes) = serde_json::to_vec(&KanbanNetworkEvent::TaskUpdated(task)) {
                                let _ = swarm.behaviour_mut().gossipsub.publish(topic.clone(), bytes);
                            }
                        }
                        // NEU: Hier fangen wir den Verbindungsbefehl ab!
                        KanbanNetworkEvent::Connect(addr_str) => {
                            if let Ok(multiaddr) = addr_str.parse::<libp2p::Multiaddr>() {
                                println!("➔ P2P-Hintergrund wählt an: {}", multiaddr);
                                if let Err(e) = swarm.dial(multiaddr) {
                                    println!("Fehler beim Wählen: {:?}", e);
                                }
                            } else {
                                println!("Ungültiges Multiaddr-Format aus der UI empfangen!");
                            }
                        }
                    }
                }
                // Netzwerk-Events abfangen
                network_event = swarm.select_next_some() => match network_event {
                    SwarmEvent::Behaviour(MyBehaviourEvent::Gossipsub(gossipsub::Event::Message { message, .. })) => {
                        if let Ok(KanbanNetworkEvent::TaskUpdated(task)) = serde_json::from_slice(&message.data) {
                            // 1. Auf Festplatte speichern
                            let _ = save_task_to_disk(&task);
                            // 2. Live-Event an SvelteKit senden, damit sich die UI automatisch aktualisiert!
                            let _ = app_handle.emit("p2p-task-update", task);
                        }
                    }
                    SwarmEvent::NewListenAddr { address, .. } => {
                        println!("P2P Node lauscht auf: {address}");
                    }
                    _ => {}
                }
            }
        }
    });

    // 6. Tauri App starten (Blockiert das Hauptprogramm, bis das Fenster geschlossen wird)
    app.run(|_, _| {});
    Ok(())
}