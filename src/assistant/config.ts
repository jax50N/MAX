/** Future integration point. Keep provider credentials on a trusted backend. */
export const assistantConfig = {
  mode: 'mock' as const,
  backendBaseUrl: '', // Set to your own authenticated backend when available.
  apiKey: undefined as never, // Never place a provider key in this client bundle.
};
