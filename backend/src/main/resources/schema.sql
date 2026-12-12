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
