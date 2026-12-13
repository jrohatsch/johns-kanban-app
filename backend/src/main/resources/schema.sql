CREATE TABLE IF NOT EXISTS task (
    id VARCHAR(255) NOT NULL,
    status VARCHAR(255),
    title VARCHAR(255),
    content TEXT,
    PRIMARY KEY (id)
);

CREATE TABLE IF NOT EXISTS status (
    name VARCHAR(255) NOT NULL,
    status_order INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY (name)
);

ALTER TABLE IF EXISTS status ADD COLUMN IF NOT EXISTS status_order INTEGER;
UPDATE status SET status_order = 0 WHERE status_order IS NULL;

CREATE TABLE IF NOT EXISTS tag (
    id VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE (name)
);

CREATE TABLE IF NOT EXISTS task_tags (
    task_id VARCHAR(255) NOT NULL,
    tag_id VARCHAR(255) NOT NULL,
    PRIMARY KEY (task_id, tag_id),
    CONSTRAINT fk_task_tags_task FOREIGN KEY (task_id) REFERENCES task(id),
    CONSTRAINT fk_task_tags_tag FOREIGN KEY (tag_id) REFERENCES tag(id)
);

INSERT INTO status (name, status_order)
SELECT 'Backlog', 0
WHERE NOT EXISTS (SELECT 1 FROM status WHERE name = 'Backlog');

INSERT INTO status (name, status_order)
SELECT 'In Progress', 1
WHERE NOT EXISTS (SELECT 1 FROM status WHERE name = 'In Progress');

INSERT INTO status (name, status_order)
SELECT 'Done', 2
WHERE NOT EXISTS (SELECT 1 FROM status WHERE name = 'Done');

CREATE TABLE IF NOT EXISTS app_user (
    id VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    picture TEXT,
    PRIMARY KEY (id),
    UNIQUE (name)
);

CREATE TABLE IF NOT EXISTS attachment (
    id VARCHAR(255) NOT NULL,
    task_id VARCHAR(255) NOT NULL,
    original_filename VARCHAR(1024) NOT NULL,
    content_type VARCHAR(255),
    file_size BIGINT NOT NULL,
    stored_filename VARCHAR(255) NOT NULL,
    uploaded_by VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id),
    UNIQUE (stored_filename),
    CONSTRAINT fk_attachment_task FOREIGN KEY (task_id) REFERENCES task(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS task_responsible_users (
    task_id VARCHAR(255) NOT NULL,
    user_id VARCHAR(255) NOT NULL,
    PRIMARY KEY (task_id, user_id),
    CONSTRAINT fk_task_responsible_users_task FOREIGN KEY (task_id) REFERENCES task(id)
);

-- Change history of tasks (audit trail). Deliberately NO foreign key from
-- task_history.task_id to task(id): the history of a deleted task must
-- survive the task itself. One row per recorded change (creation, update,
-- deletion, attachment add/remove); task_history_change holds the
-- field-level diff (old_value/new_value, NULL = unset on that side).
CREATE TABLE IF NOT EXISTS task_history (
    id VARCHAR(255) NOT NULL,
    task_id VARCHAR(255) NOT NULL,
    action VARCHAR(255) NOT NULL,
    actor VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_task_history_task_created
    ON task_history (task_id, created_at DESC);

CREATE TABLE IF NOT EXISTS task_history_change (
    task_history_id VARCHAR(255) NOT NULL,
    change_index INTEGER NOT NULL,
    field_name VARCHAR(255) NOT NULL,
    old_value TEXT,
    new_value TEXT,
    PRIMARY KEY (task_history_id, change_index),
    CONSTRAINT fk_task_history_change_history FOREIGN KEY (task_history_id)
        REFERENCES task_history(id) ON DELETE CASCADE
);
