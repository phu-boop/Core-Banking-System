export class InvalidSecureUrlError extends Error {
  constructor(setting) {
    super(`${setting} must use HTTPS except for local loopback development.`);
    this.name = "InvalidSecureUrlError";
  }
}

export function validateSecureUrl(value, setting, isProduction) {
  const uri = new URL(value);
  const loopback = ["localhost", "127.0.0.1", "[::1]"].includes(uri.hostname);
  if (
    uri.username ||
    uri.password ||
    uri.search ||
    uri.hash ||
    (uri.protocol !== "https:" &&
      !(uri.protocol === "http:" && loopback && !isProduction))
  ) {
    throw new InvalidSecureUrlError(setting);
  }
  return uri;
}
