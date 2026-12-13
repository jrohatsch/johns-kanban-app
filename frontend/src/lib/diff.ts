export type DiffLineType = "same" | "add" | "del";

export type DiffLine = {
	type: DiffLineType;
	text: string;
};

/**
 * Line-based diff of two texts (used for the markdown `content` field).
 *
 * Common prefix/suffix lines are emitted as unchanged context, the changed
 * middle section is diffed with a longest-common-subsequence pass so moved
 * or edited paragraphs show as minimal remove/add lines rather than a full
 * replacement. For very large middles (where the LCS table would be too
 * big) it falls back to removing all old lines and adding all new ones.
 */
export function diffLines(oldText: string, newText: string): DiffLine[] {
	const oldLines = (oldText ?? "").split("\n");
	const newLines = (newText ?? "").split("\n");

	let start = 0;
	while (
		start < oldLines.length &&
		start < newLines.length &&
		oldLines[start] === newLines[start]
	) {
		start++;
	}

	let oldEnd = oldLines.length;
	let newEnd = newLines.length;
	while (
		oldEnd > start &&
		newEnd > start &&
		oldLines[oldEnd - 1] === newLines[newEnd - 1]
	) {
		oldEnd--;
		newEnd--;
	}

	const result: DiffLine[] = [];
	for (let i = 0; i < start; i++) {
		result.push({ type: "same", text: oldLines[i] });
	}

	const oldMiddle = oldLines.slice(start, oldEnd);
	const newMiddle = newLines.slice(start, newEnd);
	result.push(...diffMiddle(oldMiddle, newMiddle));

	for (let i = oldEnd; i < oldLines.length; i++) {
		result.push({ type: "same", text: oldLines[i] });
	}

	// Within a changed block, show removals before additions (unified-diff style).
	const ordered: DiffLine[] = [];
	let block: DiffLine[] = [];
	const flushBlock = () => {
		ordered.push(...block.filter((line) => line.type === "del"));
		ordered.push(...block.filter((line) => line.type === "add"));
		block = [];
	};
	for (const line of result) {
		if (line.type === "same") {
			flushBlock();
			ordered.push(line);
		} else {
			block.push(line);
		}
	}
	flushBlock();
	return ordered;
}

const MAX_LCS_CELLS = 4_000_000;

function diffMiddle(oldLines: string[], newLines: string[]): DiffLine[] {
	if (oldLines.length === 0) {
		return newLines.map((text) => ({ type: "add" as const, text }));
	}
	if (newLines.length === 0 || oldLines.length * newLines.length > MAX_LCS_CELLS) {
		return [
			...oldLines.map((text) => ({ type: "del" as const, text })),
			...newLines.map((text) => ({ type: "add" as const, text })),
		];
	}

	// LCS lengths table, then backtrack from the end.
	const lengths: number[][] = Array.from({ length: oldLines.length + 1 }, () =>
		new Array<number>(newLines.length + 1).fill(0),
	);
	for (let i = oldLines.length - 1; i >= 0; i--) {
		for (let j = newLines.length - 1; j >= 0; j--) {
			lengths[i][j] =
				oldLines[i] === newLines[j]
					? lengths[i + 1][j + 1] + 1
					: Math.max(lengths[i + 1][j], lengths[i][j + 1]);
		}
	}

	const reversed: DiffLine[] = [];
	let i = 0;
	let j = 0;
	while (i < oldLines.length && j < newLines.length) {
		if (oldLines[i] === newLines[j]) {
			reversed.push({ type: "same", text: oldLines[i] });
			i++;
			j++;
		} else if (lengths[i + 1][j] >= lengths[i][j + 1]) {
			reversed.push({ type: "del", text: oldLines[i] });
			i++;
		} else {
			reversed.push({ type: "add", text: newLines[j] });
			j++;
		}
	}
	while (i < oldLines.length) {
		reversed.push({ type: "del", text: oldLines[i] });
		i++;
	}
	while (j < newLines.length) {
		reversed.push({ type: "add", text: newLines[j] });
		j++;
	}
	return reversed;
}

export function summarizeDiff(lines: DiffLine[]): { added: number; removed: number } {
	let added = 0;
	let removed = 0;
	for (const line of lines) {
		if (line.type === "add") added++;
		else if (line.type === "del") removed++;
	}
	return { added, removed };
}
