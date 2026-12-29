// The calendar of Compose asks this library for the time zone of the phone, and nothing else: no need for all of it.
export const ZoneId = { systemDefault: () => ({ id: () => "SYSTEM" }) };
export const ZoneRulesProvider = { getTzdbData: () => ({ zones: [], links: [] }) };
