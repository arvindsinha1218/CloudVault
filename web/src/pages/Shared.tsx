import { Users2 } from 'lucide-react';
import { SimpleListPage } from './SimpleListPage';

export default function Shared() {
  return <SimpleListPage title="Shared with me" path="/drive/shared-with-me" showWorkspace icon={<Users2 className="h-7 w-7" />}
    empty="Files that other people share with you will appear here" />;
}
