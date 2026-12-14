import { getAccessToken } from "$lib/auth";
import { DEMO_MODE, installDemoBackend, openDemoEventSource } from "$lib/demo";

// Demo mode (GitHub Pages): serve all /api requests from the browser-local
// mock backend instead of a real server (see $lib/demo).
if (DEMO_MODE) installDemoBackend();

export type UserAccount = {
	id: string;
	name: string;
	picture?: string;
};

export type UserInput = {
	name?: string;
	picture?: string;
};

export async function getUsers(baseUrl: string = BACKEND_API_URL): Promise<UserAccount[]> {
	return requestJson<UserAccount[]>(baseUrl, "/users");
}

export async function getCurrentUser(baseUrl: string = BACKEND_API_URL): Promise<UserAccount> {
	return requestJson<UserAccount>(baseUrl, "/users/me");
}

export async function updateUser(
	baseUrl: string = BACKEND_API_URL,
	id: string,
	input: UserInput,
): Promise<UserAccount> {
	return requestJson<UserAccount>(baseUrl, `/users/${encodeURIComponent(id)}`, {
		method: "PATCH",
		body: JSON.stringify(input),
	});
}

export async function deleteUser(
	baseUrl: string = BACKEND_API_URL,
	id: string,
): Promise<void> {
	await requestJson<void>(baseUrl, `/users/${encodeURIComponent(id)}`, {
		method: "DELETE",
	});
}

export async function uploadUserPicture(
	baseUrl: string = BACKEND_API_URL,
	id: string,
	file: File,
): Promise<UserAccount> {
	const formData = new FormData();
	formData.append("file", file);
	const accessToken = await getAccessToken();
	const response = await fetch(`${baseUrl}/users/${encodeURIComponent(id)}/picture`, {
		method: "POST",
		body: formData,
		headers: accessToken ? { Authorization: `Bearer ${accessToken}` } : undefined,
	});

	if (!response.ok) {
		const errorBody = await response.text();
		throw new Error(
			`Request failed: ${response.status} ${response.statusText} ${errorBody}`,
		);
	}

	const text = await response.text();
	if (!text) {
		throw new Error("Empty response from server");
	}
	return JSON.parse(text) as UserAccount;
}

export async function deleteUserPicture(
	baseUrl: string = BACKEND_API_URL,
	id: string,
): Promise<UserAccount> {
	const accessToken = await getAccessToken();
	const response = await fetch(`${baseUrl}/users/${encodeURIComponent(id)}/picture`, {
		method: "DELETE",
		headers: accessToken ? { Authorization: `Bearer ${accessToken}` } : undefined,
	});

	if (!response.ok) {
		const errorBody = await response.text();
		throw new Error(
			`Request failed: ${response.status} ${response.statusText} ${errorBody}`,
		);
	}

	const text = await response.text();
	if (!text) {
		throw new Error("Empty response from server");
	}
	return JSON.parse(text) as UserAccount;
}

export type Task = {
	id: string;
	title?: string;
	tags?: string[];
	status?: string;
	content?: string;
	responsibleUsers?: string[];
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

export const BACKEND_API_URL =
	import.meta.env.VITE_API_BASE_URL !== undefined
		? import.meta.env.VITE_API_BASE_URL
		: DEMO_MODE
			? "/api"
			: "http://localhost:8080/api";

	async function requestJson<T>(
		baseUrl: string,
		path: string,
		options: RequestInit = {},
	): Promise<T> {
		const url = `${baseUrl}${path}`;
		const accessToken = await getAccessToken();
		const response = await fetch(url, {
			...options,
			headers: {
				"Content-Type": "application/json",
				Accept: "application/json",
				...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}),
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
	responsibleUsers?: string[];
};

export async function getTasks(
	baseUrl: string = BACKEND_API_URL,
	filters: {
		title?: string;
		content?: string;
		status?: string;
		tags?: string[];
		responsibleUsers?: string[];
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
	if (filters.responsibleUsers && filters.responsibleUsers.length > 0) {
		for (const userId of filters.responsibleUsers) {
			if (userId.trim()) params.append("responsibleUsers", userId.trim());
		}
	}
	params.set("page", String(pageNumber));
	params.set("size", String(pageSize));

	const page = await requestJson<TaskPage>(baseUrl, `/tasks?${params.toString()}`);
	return Array.isArray(page?.content) ? page.content : [];
}

export async function getAvailableTags(
	baseUrl: string = BACKEND_API_URL,
	page: number = 0,
	size: number = 1000,
): Promise<string[]> {
	const params = new URLSearchParams();
	params.set("page", String(page));
	params.set("size", String(size));

	const response = await requestJson<unknown>(baseUrl, `/tags?${params.toString()}`);
	const rawTags = Array.isArray(response)
		? response
		: Array.isArray((response as { content?: unknown[] } | undefined)?.content)
			? (response as { content: unknown[] }).content
			: [];

	return rawTags
		.map((tag) => {
			if (typeof tag === "string") {
				return tag.trim();
			}
			if (tag && typeof tag === "object" && "name" in tag) {
				return String((tag as { name?: string }).name ?? "").trim();
			}
			return "";
		})
		.filter(Boolean);
}

export async function getStatuses(
	baseUrl: string = BACKEND_API_URL,
	page: number = 0,
	size: number = 1000,
): Promise<string[]> {
	const params = new URLSearchParams();
	params.set("page", String(page));
	params.set("size", String(size));

	const response = await requestJson<TagPage>(baseUrl, `/status?${params.toString()}`);
	return Array.isArray(response?.content) ? response.content : [];
}

export async function createTag(
	baseUrl: string = BACKEND_API_URL,
	tag: string,
): Promise<string> {
	const trimmedTag = tag.trim();
	if (!trimmedTag) {
		return "";
	}

	const created = await requestJson<{ name?: string }>(baseUrl, "/tags/create", {
		method: "POST",
		body: JSON.stringify({ name: trimmedTag }),
	});

	return created?.name?.trim() || trimmedTag;
}

export async function createStatus(
	baseUrl: string = BACKEND_API_URL,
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
	baseUrl: string = BACKEND_API_URL,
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

export type StatusRename = {
	oldName: string;
	newName: string;
};

export async function renameStatuses(
	baseUrl: string = BACKEND_API_URL,
	statusRenames: StatusRename[],
): Promise<string[]> {
	return requestJson<string[]>(baseUrl, "/status/rename", {
		method: "PATCH",
		body: JSON.stringify(statusRenames),
	});
}

export async function reorderStatuses(
	baseUrl: string = BACKEND_API_URL,
	orderedStatuses: string[],
): Promise<string[]> {
	return requestJson<string[]>(baseUrl, "/status/order", {
		method: "PATCH",
		body: JSON.stringify(orderedStatuses),
	});
}

export async function createTask(
	baseUrl: string = BACKEND_API_URL,
	task: TaskInput,
): Promise<Task> {
	return requestJson<Task>(baseUrl, "/tasks/create", {
		method: "POST",
		body: JSON.stringify(task),
	});
}

export async function updateTask(
	baseUrl: string = BACKEND_API_URL,
	id: string,
	task: TaskInput,
): Promise<Task> {
	return requestJson<Task>(baseUrl, `/tasks/${encodeURIComponent(id)}`, {
		method: "PATCH",
		body: JSON.stringify(task),
	});
}

/** Duplicates a task on the backend (fields, tags, responsible users and attachments) under a new id. */
export async function copyTask(
	baseUrl: string = BACKEND_API_URL,
	id: string,
): Promise<Task> {
	return requestJson<Task>(baseUrl, `/tasks/${encodeURIComponent(id)}/copy`, {
		method: "POST",
	});
}

export async function deleteTask(
	baseUrl: string = BACKEND_API_URL,
	id: string,
): Promise<void> {
	await requestJson<void>(baseUrl, `/tasks/${encodeURIComponent(id)}`, {
		method: "DELETE",
	});
}

export type TaskHistoryAction =
	| "CREATED"
	| "UPDATED"
	| "DELETED"
	| "ATTACHMENT_ADDED"
	| "ATTACHMENT_DELETED";

export type TaskFieldChange = {
	field: string;
	/** Previous value; null when the field was unset (e.g. on CREATED). */
	oldValue: string | null;
	/** New value; null when the field was unset (e.g. on DELETED). */
	newValue: string | null;
};

export type TaskHistoryEntry = {
	id: string;
	taskId: string;
	action: TaskHistoryAction;
	/** Keycloak subject of the user who made the change; null for system changes. */
	actor: string | null;
	createdAt: string;
	changes: TaskFieldChange[];
};

/** Change history of a task, newest entry first. Retained after the task is deleted. */
export async function getTaskHistory(
	baseUrl: string = BACKEND_API_URL,
	taskId: string,
): Promise<TaskHistoryEntry[]> {
	const history = await requestJson<TaskHistoryEntry[]>(
		baseUrl,
		`/tasks/${encodeURIComponent(taskId)}/history`,
	);
	return Array.isArray(history) ? history : [];
}

export type TaskAttachment = {
	id: string;
	taskId: string;
	originalFilename: string;
	contentType?: string;
	fileSize: number;
	uploadedBy?: string;
	createdAt: string;
	downloadUrl: string;
};

export async function uploadTaskAttachment(
	baseUrl: string = BACKEND_API_URL,
	taskId: string,
	file: File,
): Promise<TaskAttachment> {
	const formData = new FormData();
	formData.append("file", file);
	const accessToken = await getAccessToken();
	const response = await fetch(`${baseUrl}/tasks/${encodeURIComponent(taskId)}/attachments`, {
		method: "POST",
		body: formData,
		headers: accessToken ? { Authorization: `Bearer ${accessToken}` } : undefined,
	});

	if (!response.ok) {
		const errorBody = await response.text();
		throw new Error(
			`Request failed: ${response.status} ${response.statusText} ${errorBody}`,
		);
	}

	const text = await response.text();
	if (!text) {
		throw new Error("Empty response from server");
	}
	return JSON.parse(text) as TaskAttachment;
}

export function openTasksEventSource(
	baseUrl: string,
	onTasksUpdated: () => void,
): EventSource {
	if (DEMO_MODE) return openDemoEventSource(onTasksUpdated);
	const eventSource = new EventSource(`${baseUrl}/tasks/stream`);

	eventSource.addEventListener("tasks-updated", () => {
		onTasksUpdated();
	});

	eventSource.onerror = () => {
		console.warn("SSE connection to tasks stream disconnected; reconnecting automatically");
	};

	return eventSource;
}
