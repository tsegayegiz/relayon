/** An error that is safe to show to the API caller, with an HTTP status and a stable code. */
export class ApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string,
  ) {
    super(message);
  }
}

export const notFound = (what = 'Not found') => new ApiError(404, 'not_found', what);
export const badRequest = (message: string) => new ApiError(400, 'bad_request', message);
export const forbidden = (message = 'Not allowed') => new ApiError(403, 'forbidden', message);
