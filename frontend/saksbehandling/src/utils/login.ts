import { matchPath } from "react-router";
import { OVERSIKT_PATH, SAK_PATH } from "./constants";

export function loginUrl({
  pathname,
  search,
  hash,
}: Pick<Location, "pathname" | "search" | "hash">) {
  const erRetursti = matchPath(OVERSIKT_PATH, pathname) || matchPath(SAK_PATH, pathname);
  const redirect = erRetursti ? `${pathname}${search}${hash}` : OVERSIKT_PATH;
  return `/oauth2/login?redirect=${encodeURIComponent(redirect)}`;
}
