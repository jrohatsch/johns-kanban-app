use futures::stream::StreamExt;
use libp2p::{
    gossipsub,
    identity,
    kad,
    noise,
    tcp,
    yamux,
    swarm::{ NetworkBehaviour, SwarmEvent },
    Multiaddr,
    PeerId,
    SwarmBuilder,
};
use std::error::Error;
use std::time::Duration;
use std::sync::{Mutex, Arc};
use serde::{ Deserialize, Serialize };
use tauri::{ Emitter, State };

// --- KANBAN DATENSTRUKTUREN ---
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

#[derive(Serialize, Deserialize, Debug, Clone)]
struct PeerInfo {
    address: Multiaddr,
}

#[derive(Serialize, Deserialize, Debug, Clone)]
enum NetworkEvent {
    TaskUpdated(KanbanTask),
    Connect(PeerInfo),
}

// Globaler Zustand für Tauri, um Nachrichten ins P2P-Netzwerk zu schicken
struct AppState {
    p2p_sender: Mutex<tokio::sync::mpsc::UnboundedSender<NetworkEvent>>,
    local_peer_id: String,
    local_address: Arc<Mutex<String>>,
}

#[derive(NetworkBehaviour)]
struct MyBehaviour {
    gossipsub: gossipsub::Behaviour,
    kademlia: kad::Behaviour<kad::store::MemoryStore>,
}

// tauri command for the UI to connect to a peer
#[tauri::command]
fn connect_to_peer(address: String, state: State<'_, AppState>) -> Result<(), String> {
    println!("UI fordert Verbindung an zu: {}", address);
    let sender = state.p2p_sender.lock().unwrap();

    // Parse multiaddr with proper error handling
    let multiaddr: Multiaddr = address.parse().map_err(|e| format!("Ungültige Multiaddr: {}", e))?;

    // Adresse in den Channel werfen
    if let Err(e) = sender.send(NetworkEvent::Connect(PeerInfo { address: multiaddr })) {
        return Err(format!("Kanal-Fehler: {}", e));
    }
    Ok(())
}

// tauri command for the UI to update a task and send it to the P2P network
#[tauri::command]
fn update_task_from_ui(task: KanbanTask, state: State<'_, AppState>) -> Result<(), String> {
    println!("UI hat Task geändert: {}", task.title);
    let sender = state.p2p_sender.lock().unwrap();
    let _ = sender.send(NetworkEvent::TaskUpdated(task));
    Ok(())
}

// tauri command to get the local peer ID and address (for display in the UI)
#[tauri::command]
fn get_local_peer_info(state: State<'_, AppState>) -> Result<String, String> {
    let addr = state.local_address.lock().unwrap().clone();
    println!("UI fragt lokale Peer-Info ab: {} @ {}", state.local_peer_id, addr);
    Ok(format!("{}/p2p/{}", addr, state.local_peer_id))
}

// save the task to disk in a markdown file
fn save_task_to_disk(task: &KanbanTask) -> Result<(), Box<dyn Error>> {
    let tasks_dir = std::path::Path::new("tasks");
    if !tasks_dir.exists() {
        std::fs::create_dir(tasks_dir)?;
    }
    let file_content = format!(
        "---\nid: {}\ntitle: {}\n---\n\n{}",
        task.id,
        task.title,
        task.markdown_content
    );
    let file_path = tasks_dir.join(format!("{}.md", task.id));
    std::fs::write(file_path, file_content)?;
    Ok(())
}

// --- MAIN FUNCTION ---
#[tokio::main]
async fn main() -> Result<(), Box<dyn Error>> {
    // 1. Channel für die Kommunikation von Tauri -> P2P Netzwerk erstellen
    let (tx, mut rx) = tokio::sync::mpsc::unbounded_channel::<NetworkEvent>();

    // 2. Generiere P2P Identität
    let local_key = identity::Keypair::generate_ed25519();
    let local_peer_id = PeerId::from(local_key.public());
    println!("Lokale Peer-ID: {local_peer_id}");

    // save local peer info to app state for ui display
    let local_address = Arc::new(Mutex::new(String::new())); // Will be updated when the swarm starts listening

    // 3. P2P Swarm aufbauen
    let mut swarm = SwarmBuilder::with_existing_identity(local_key)
        .with_tokio()
        .with_tcp(tcp::Config::default(), noise::Config::new, yamux::Config::default)?
        .with_behaviour(|key| {
            let gossipsub_config = gossipsub::ConfigBuilder
                ::default()
                .heartbeat_interval(Duration::from_secs(1))
                .validation_mode(gossipsub::ValidationMode::Strict)
                .build()
                .map_err(|msg| std::io::Error::new(std::io::ErrorKind::Other, msg))?;
            let gossipsub = gossipsub::Behaviour::new(
                gossipsub::MessageAuthenticity::Signed(key.clone()),
                gossipsub_config
            )?;
            let kademlia = kad::Behaviour::new(
                local_peer_id,
                kad::store::MemoryStore::new(local_peer_id)
            );
            Ok(MyBehaviour { gossipsub, kademlia })
        })?
        .build();

    let topic = gossipsub::IdentTopic::new("kanban-global-sync");
    swarm.behaviour_mut().gossipsub.subscribe(&topic)?;
    swarm.listen_on("/ip4/0.0.0.0/tcp/0".parse()?)?;

    // 4. initialize Tauri App with global app state
    let app = tauri::Builder
        ::default()
        .manage(AppState {
            p2p_sender: Mutex::new(tx),
            local_peer_id: local_peer_id.to_string(),
            local_address: local_address.clone(),
        })
        .invoke_handler(tauri::generate_handler![update_task_from_ui, connect_to_peer, get_local_peer_info])
        .build(tauri::generate_context!())
        .expect("Fehler beim Starten von Tauri");

    let app_handle = app.handle().clone();
    let local_address_shared = local_address.clone();

    // 5. ASYNCHRONEN NETZWERK-THREAD STARTEN
    tokio::spawn(async move {
        loop {
            tokio::select! {
                // Nachrichten aus der Tauri-UI abfangen und ins globale P2P-Netz jagen
                Some(event) = rx.recv() => {
                    match event {
                        NetworkEvent::TaskUpdated(task) => {
                            if let Ok(bytes) = serde_json::to_vec(&NetworkEvent::TaskUpdated(task)) {
                                let _ = swarm.behaviour_mut().gossipsub.publish(topic.clone(), bytes);
                            }
                        }
                        NetworkEvent::Connect(peer_info) => {
                            let multiaddr = peer_info.address;
                                println!("➔ Dialing up: {}", multiaddr);
                                if let Err(e) = swarm.dial(multiaddr) {
                                    println!("ERROR: {:?}", e);
                                }
                        }
                    }
                }
                // Netzwerk-Events abfangen
                network_event = swarm.select_next_some() => match network_event {
                    SwarmEvent::Behaviour(MyBehaviourEvent::Gossipsub(gossipsub::Event::Message { message, .. })) => {
                        if let Ok(NetworkEvent::TaskUpdated(task)) = serde_json::from_slice(&message.data) {
                            // 1. Auf Festplatte speichern
                            let _ = save_task_to_disk(&task);
                            // 2. Live-Event an SvelteKit senden, damit sich die UI automatisch aktualisiert!
                            let _ = app_handle.emit("p2p-task-update", task);
                        }
                    }
                    SwarmEvent::NewListenAddr { address, .. } => {
                        println!("P2P Node lauscht auf: {address}");
                        *local_address_shared.lock().unwrap() = address.to_string();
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
