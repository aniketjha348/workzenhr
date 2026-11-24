export type FeedbackType = "success" | "error" | "warning" | "info" | "delete" | "confirm";

export interface ToastOptions {
  message: string;
  description?: string;
  type?: "success" | "error" | "warning" | "info";
  duration?: number;
}

export interface ToastItem extends ToastOptions {
  id: string;
}

export interface AlertOptions {
  title: string;
  description?: string;
  confirmLabel?: string;
  cancelLabel?: string;
  isLoading?: boolean;
  persistent?: boolean;
  onConfirm?: () => void | Promise<void>;
  onCancel?: () => void;
}

export interface FeedbackContextType {
  showToast: (options: ToastOptions) => void;
  success: (message: string, description?: string) => void;
  error: (message: string, description?: string) => void;
  warning: (message: string, description?: string) => void;
  info: (message: string, description?: string) => void;
  showAlert: (options: AlertOptions) => void;
  showConfirm: (options: AlertOptions) => void;
  showDelete: (options: AlertOptions) => void;
  hideToast: (id: string) => void;
  clearAllToasts: () => void;
}
