import { useRef, useState } from "react";
import type { UtilityField } from "../lib/utilitiesSchema";
import { MAX_FILE_BYTES, isFile, type UtilityFile, type UtilityValue } from "../lib/utilities";

interface Props {
  field: UtilityField;
  value: UtilityValue | undefined;
  isRequired?: boolean;
  onChange: (value: UtilityValue) => void;
}

const INPUT_CLASS_NAME =
  "mt-1 w-full rounded-lg border border-gray-200 px-3 py-2 text-sm transition-colors focus:border-brand-teal";

export function UtilityFieldControl({ field, value, isRequired, onChange }: Props) {
  const id = `utility-${field.flag}`;
  const helpId = `${id}-help`;
  return (
    <div>
      {field.type === "checkbox" ? (
        <label htmlFor={id} className="flex items-center gap-2 text-sm text-gray-700">
          <input id={id} type="checkbox" checked={value === true} aria-describedby={helpId}
            onChange={(e) => onChange(e.target.checked)} />
          {field.label}
        </label>
      ) : (
        <>
          <label htmlFor={id} className="flex items-baseline gap-1.5 text-sm text-gray-700">
            <span>{field.label}</span>
            {isRequired && <span className="text-rose-600">*</span>}
            <span className="font-mono text-[10px] text-gray-500">-{field.flag}</span>
          </label>
          {field.type === "file" ? (
            <FilePicker id={id} helpId={helpId} accept={field.accept} value={isFile(value) ? value : undefined}
              onChange={onChange} />
          ) : (
            <input id={id} type={field.type === "number" ? "number" : "text"} aria-describedby={helpId}
              value={typeof value === "string" ? value : ""}
              onChange={(e) => onChange(e.target.value)}
              className={INPUT_CLASS_NAME} />
          )}
        </>
      )}
      <p id={helpId} className="mt-1 text-xs text-gray-500">{field.help}</p>
      <ExampleChip field={field} />
    </div>
  );
}

interface FilePickerProps {
  id: string;
  helpId: string;
  accept?: string;
  value: UtilityFile | undefined;
  onChange: (value: UtilityValue) => void;
}

/**
 * Opens the system file dialog. The browser hides the file's path, so the contents are read here
 * and uploaded with the run; they stay in page memory and are never saved with the form.
 */
function FilePicker({ id, helpId, accept, value, onChange }: FilePickerProps) {
  const inputRef = useRef<HTMLInputElement>(null);
  const [error, setError] = useState<string | null>(null);

  const handlePick = async (file: File | undefined) => {
    // Cleared so picking the same file again (after editing it) still fires a change.
    if (inputRef.current) inputRef.current.value = "";
    if (!file) return;
    if (file.size > MAX_FILE_BYTES) {
      setError(`${file.name} is larger than 5 MB.`);
      return;
    }
    try {
      onChange({ name: file.name, content: await readText(file) });
      setError(null);
    } catch {
      setError(`Could not read ${file.name}.`);
    }
  };

  return (
    <div className="mt-1">
      <input ref={inputRef} id={id} type="file" accept={accept} aria-describedby={helpId} className="sr-only"
        onChange={(e) => handlePick(e.target.files?.[0])} />
      <div className="flex flex-wrap items-center gap-2">
        <button type="button" onClick={() => inputRef.current?.click()}
          className="rounded-lg border border-gray-200 px-3 py-2 text-sm text-gray-700 transition-colors hover:border-brand-teal">
          {value ? "Change file…" : "Choose file…"}
        </button>
        {value ? (
          <>
            <span className="break-all font-mono text-xs text-gray-700" data-testid={`${id}-name`}>{value.name}</span>
            <button type="button" onClick={() => onChange("")}
              className="text-xs text-gray-500 underline hover:text-rose-700">
              Remove
            </button>
          </>
        ) : (
          <span className="text-xs text-gray-500">No file chosen</span>
        )}
      </div>
      {error && <p role="alert" className="mt-1 text-xs text-rose-700">{error}</p>}
    </div>
  );
}

/** UTF-8, with a leading byte-order mark dropped (as Excel writes one). */
function readText(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result ?? ""));
    reader.onerror = () => reject(reader.error);
    reader.readAsText(file, "utf-8");
  });
}

/** Lightly highlighted so it reads as a sample to copy from, not as a value already entered. */
function ExampleChip({ field }: { field: UtilityField }) {
  return (
    <p className="mt-1 text-xs text-gray-500">
      {field.type === "checkbox" ? "CLI flag " : "e.g. "}
      <code className="break-all rounded bg-brand-teal/10 px-1.5 py-0.5 font-mono text-[11px] text-brand-tealInk">
        {field.example}
      </code>
    </p>
  );
}
