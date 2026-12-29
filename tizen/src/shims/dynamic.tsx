import { lazy, Suspense, type ComponentType } from "react";
type Loaded<P> = ComponentType<P> | { default: ComponentType<P> };
/** next/dynamic for one bundled file. */
export default function dynamic<P extends object>(load: () => Promise<Loaded<P>>, options: { loading?: ComponentType } = {}) {
  const Screen = lazy(async () => { const loaded = await load(); return "default" in loaded ? loaded : { default: loaded }; }) as unknown as ComponentType<P>;
  const Loading = options.loading;
  return function Dynamic(props: P) { return <Suspense fallback={Loading ? <Loading /> : null}><Screen {...props} /></Suspense>; };
}
