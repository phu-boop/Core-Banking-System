export class InvalidSecureUrlError extends Error {
  constructor(setting: string);
}
export function validateSecureUrl(value: string, setting: string, isProduction: boolean): URL;
