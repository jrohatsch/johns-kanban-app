export type TaskStatus = "ToDo" | "InProgress" | "Done";

export type TaskFrontmatter = {
	title: string;
	status: TaskStatus | string;
	tags?: string[];
};

export type BoardTask = {
	id: string;
	frontmatter: TaskFrontmatter;
	markdown_content: string;
};

export const DEFAULT_API_BASE_URL =
	import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080/api";

function normalizeBaseUrl(baseUrl: string): string {
	return baseUrl.trim().replace(/\/$/, "");
}

async function requestJson<T>(
	baseUrl: string,
	path: string,
	options: RequestInit = {},
): Promise<T> {
	const url = `${normalizeBaseUrl(baseUrl)}${path}`;
	const response = await fetch(url, {
		...options,
		headers: {
			"Content-Type": "application/json",
			Accept: "application/json",
			...(options.headers ?? {}),
		},
	});

	if (!response.ok) {
		const errorBody = await response.text();
		throw new Error(
			`Request failed for ${url}: ${response.status} ${response.statusText} ${errorBody}`,
		);
	}

	const text = await response.text();
	return text ? (JSON.parse(text) as T) : (undefined as T);
}

export async function getTasks(baseUrl: string = DEFAULT_API_BASE_URL): Promise<BoardTask[]> {
	const tasks = await requestJson<BoardTask[]>(baseUrl, "/tasks");
	return Array.isArray(tasks) ? tasks : [];
}

export async function createTask(
	baseUrl: string,
	task: BoardTask,
): Promise<BoardTask> {
	return requestJson<BoardTask>(baseUrl, "/tasks", {
		method: "POST",
		body: JSON.stringify(task),
	});
}

export async function updateTask(
	baseUrl: string,
	task: BoardTask,
): Promise<BoardTask> {
	return requestJson<BoardTask>(baseUrl, `/tasks/${task.id}`, {
		method: "PUT",
		body: JSON.stringify(task),
	});
}
