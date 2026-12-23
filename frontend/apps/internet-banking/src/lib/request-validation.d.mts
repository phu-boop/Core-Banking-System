export function isUuid(value: string): boolean;
export function isValidTransferInput(value: unknown): value is {
  sourceAccountId: string;
  destinationAccountId: string;
  amount: string;
};
export function isSameOriginMutation(origin: string | null, authUrl: string | undefined): boolean;
