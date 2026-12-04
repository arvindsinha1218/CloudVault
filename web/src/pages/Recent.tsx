import { Clock } from 'lucide-react';
import { SimpleListPage } from './SimpleListPage';

export default function Recent() {
  return <SimpleListPage title="Recent" path="/drive/recent" icon={<Clock className="h-7 w-7" />} empty="Files you open or upload will appear here" />;
}
