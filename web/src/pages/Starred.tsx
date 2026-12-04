import { Star } from 'lucide-react';
import { SimpleListPage } from './SimpleListPage';

export default function Starred() {
  return <SimpleListPage title="Starred" path="/drive/starred" icon={<Star className="h-7 w-7" />} empty="Star files to find them quickly here" />;
}
