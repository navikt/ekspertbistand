import useSWR from "swr";
import { z } from "zod";
import { fetchJson } from "../../utils/api";
import { EKSPERTBISTAND_REFUSJON_VEDTAK_PATH } from "../utils/constants";

const refusjonsvedtakSchema = z
  .object({
    utfall: z.enum(["GODKJENN", "GODKJENN_REDUSERT", "AVSLAA"]),
    godkjentBelopKroner: z.number().int().nonnegative(),
    vedtaksdato: z.iso.date(),
    begrunnelseArbeidsgiver: z.string().nullable().optional(),
  })
  .refine(
    (vedtak) =>
      vedtak.utfall === "AVSLAA"
        ? vedtak.godkjentBelopKroner === 0
        : vedtak.godkjentBelopKroner > 0,
    "Beløpet må være null ved avslag og positivt ved godkjenning"
  );

export type Refusjonsvedtak = z.infer<typeof refusjonsvedtakSchema>;

export function useRefusjonsvedtak(id: string | undefined) {
  const { data, error, isLoading } = useSWR<Refusjonsvedtak, Error>(
    id ? EKSPERTBISTAND_REFUSJON_VEDTAK_PATH(id) : null,
    async (url: string) => refusjonsvedtakSchema.parse(await fetchJson<unknown>(url))
  );
  return { vedtak: data, error, isLoading };
}
