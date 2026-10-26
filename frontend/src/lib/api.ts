export type Task = {
	id: string;
	title?: string;
	tags?: string[];
	status?: string;
	content?: string;
};

export type TaskPage = {
	content: Task[];
	totalElements: number;
	totalPages: number;
	number: number;
	size: number;
};

export type TagPage = {
	content: string[];
	totalElements: number;
	totalPages: number;
	number: number;
	size: number;
};

export const DEFAULT_API_BASE_URL =
	import.meta.env.VITE_API_BASE_URL ?? "http://localhost:8080";

function normalizeBaseUrl(baseUrl: string): string {
	return baseUrl.trim().replace(/\/$/, "").replace(/\/api$/, "");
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
	if (!text) {
		return undefined as T;
	}

	try {
		return JSON.parse(text) as T;
	} catch {
		return text as T;
	}
}

export function normalizeStatus(status?: string): string {
	return status === undefined ? "undefined" : status;
}

export type TaskInput = {
	title?: string;
	tags?: string[];
	status?: string;
	content?: string;
};

export async function getTasks(
	baseUrl: string = DEFAULT_API_BASE_URL,
	filters: {
		title?: string;
		content?: string;
		status?: string;
		tags?: string[];
		page?: number;
		size?: number;
	} = {},
): Promise<Task[]> {
	const params = new URLSearchParams();
	const pageNumber = filters.page ?? 0;
	const pageSize = filters.size ?? 20;

	if (filters.title) params.set("title", filters.title);
	if (filters.content) params.set("content", filters.content);
	if (filters.status) params.set("status", filters.status);
	if (filters.tags && filters.tags.length > 0) {
		for (const tag of filters.tags) {
			if (tag.trim()) params.append("tags", tag.trim());
		}
	}
	params.set("page", String(pageNumber));
	params.set("size", String(pageSize));

	const page = await requestJson<TaskPage>(baseUrl, `/tasks?${params.toString()}`);
	return Array.isArray(page?.content) ? page.content : [];
}

export async function getAvailableTags(
	baseUrl: string = DEFAULT_API_BASE_URL,
	page: number = 0,
	size: number = 1000,
): Promise<string[]> {
	const params = new URLSearchParams();
	params.set("page", String(page));
	params.set("size", String(size));

	const response = await requestJson<TagPage>(baseUrl, `/tags?${params.toString()}`);
	return Array.isArray(response?.content) ? response.content : [];
}

export async function getStatuses(
	baseUrl: string = DEFAULT_API_BASE_URL,
	page: number = 0,
	size: number = 1000,
): Promise<string[]> {
	const params = new URLSearchParams();
	params.set("page", String(page));
	params.set("size", String(size));

	const response = await requestJson<TagPage>(baseUrl, `/status?${params.toString()}`);
	return Array.isArray(response?.content) ? response.content : [];
}

export async function createStatus(
	baseUrl: string = DEFAULT_API_BASE_URL,
	status: string,
): Promise<string> {
	const trimmedStatus = status.trim();
	if (!trimmedStatus) {
		return "";
	}

	return requestJson<string>(baseUrl, "/status/create", {
		method: "POST",
		body: JSON.stringify(trimmedStatus),
	});
}

export async function deleteStatus(
	baseUrl: string = DEFAULT_API_BASE_URL,
	status: string,
): Promise<void> {
	const trimmedStatus = status.trim();
	if (!trimmedStatus) {
		return;
	}

	await requestJson<void>(baseUrl, `/status/${encodeURIComponent(trimmedStatus)}`, {
		method: "DELETE",
	});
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

export async function updateTask(
	baseUrl: string = DEFAULT_API_BASE_URL,
	id: string,
	task: TaskInput,
): Promise<Task> {
	return requestJson<Task>(baseUrl, `/tasks/${encodeURIComponent(id)}`, {
		method: "PATCH",
		body: JSON.stringify(task),
	});
}
