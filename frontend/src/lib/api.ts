export type TaskStatus = "Backlog" | "InProgress" | "Done";

export type Task = {
	id: string;
	title?: string;
	tags?: string[];
	status?: string;
	content?: string;
};

export const DEFAULT_API_BASE_URL =
	import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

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

export function normalizeStatus(status?: string): TaskStatus {
	const normalized = (status ?? "").trim();

	if (normalized === "InProgress" || normalized === "in progress" || normalized === "In Progress") {
		return "InProgress";
	}

	if (normalized === "Done" || normalized === "done") {
		return "Done";
	}

	return "Backlog";
}

export type TaskInput = {
	title?: string;
	tags?: string[];
	status?: string;
	content?: string;
};

export async function getTasks(baseUrl: string = DEFAULT_API_BASE_URL): Promise<Task[]> {
	const tasks = await requestJson<Task[]>(baseUrl, "/tasks");
	return Array.isArray(tasks) ? tasks : [];
}

export async function createTask(
	baseUrl: string = DEFAULT_API_BASE_URL,
	task: TaskInput,
): Promise<Task> {
	return requestJson<Task>(baseUrl, "/tasks/create", {
		method: "POST",
		body: JSON.stringify(task),
	});
}
